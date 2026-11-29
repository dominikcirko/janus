package janus.auth.oauth2.token.application.service;

import janus.auth.config.TokenExchangeProperties;
import janus.auth.jose.jwt.application.port.in.usecase.TokenServiceUseCase;
import janus.auth.jose.jwt.domain.model.TokenIssuanceContext;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.application.port.out.TenantIssuerLookup;
import janus.auth.oauth2.token.application.port.usecase.TokenExchangeUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class TokenExchangeService implements TokenExchangeUseCase {

    /**
     * Requires 43-128 characters, using only ASCII letters, digits,
     * and {@code .}, {@code _}, {@code ~}, or {@code -}.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7636#section-4.1">RFC 7636, Section 4.1</a>
     */
    private static final Pattern CODE_VERIFIER_PATTERN = Pattern.compile("[A-Za-z0-9._~-]{43,128}");

    private final RegisteredClientRepository clientRepository;
    private final ClientTenantResolver clientTenantResolver;
    private final AuthorizationCodeRepository authorizationCodeRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenServiceUseCase tokenService;
    private final TenantIssuerLookup tenantIssuerLookup;
    private final TokenExchangeProperties properties;
    private final PlatformTransactionManager transactionManager;

    @Override
    public TokenOutput exchange(TokenInput input) {
        validateRequest(input);

        UUID tenantId;
        try {
            tenantId = clientTenantResolver.resolveClientTenant(input.clientId());
        } catch (InvalidRequestException ex) {
            throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
        }

        var transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // hibernate needs the tenant before the transaction opens its session.
        return TenantContext.callWithTenant(tenantId,
                () -> transaction.execute(_ -> exchangeForTenant(input)));
    }

    private TokenOutput exchangeForTenant(TokenInput input) {
        RegisteredClient client = clientRepository.findByClientId(input.clientId())
                .orElseThrow(() -> new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials"));
        authenticateClient(client, input);

        if (!client.isActive() || !client.getGrantTypes().contains(GrantType.AUTHORIZATION_CODE)) {
            throw new TokenException(TokenError.UNAUTHORIZED_CLIENT,
                    "Client is not authorized to exchange authorization codes");
        }

        String codeHash = HexFormat.of().formatHex(sha256(input.code()));
        AuthorizationCodeGrant grant = authorizationCodeRepository.findByCodeHash(codeHash)
                .orElseThrow(() -> new TokenException(TokenError.INVALID_GRANT,
                        "Authorization code is invalid or already consumed"));
        validateGrant(grant, input, client);
        validateCodeVerifier(input.codeVerifier(), grant);

        String issuer = tenantIssuerLookup.getIssuer(TenantContext.currentTenantId());
        var context = new TokenIssuanceContext(issuer, grant.userId().toString(),
                properties.audience(), properties.accessTokenLifetime(), Map.of());

        if (!authorizationCodeRepository.markConsumedIfValid(codeHash, Instant.now())) {
            throw new TokenException(TokenError.INVALID_GRANT,
                    "Authorization code has expired or was already consumed");
        }

        String accessToken = tokenService.issueAccessJwt(context, client.getClientId(), grant.scopes());
        return new TokenOutput(accessToken, "Bearer", properties.accessTokenLifetime().toSeconds(), grant.scopes());
    }

    private void validateRequest(TokenInput input) {
        if (input == null) {
            throw new TokenException(TokenError.INVALID_REQUEST, "Token request is required");
        }
        requireParameter(input.grantType(), "grant_type");
        if (!GrantType.AUTHORIZATION_CODE.value().equals(input.grantType())) {
            throw new TokenException(TokenError.UNSUPPORTED_GRANT_TYPE, "Only authorization_code is supported");
        }
        requireParameter(input.clientId(), "client_id");
        requireParameter(input.code(), "code");
        requireParameter(input.redirectUri(), "redirect_uri");
        requireParameter(input.codeVerifier(), "code_verifier");
        if (input.authenticationMethod() == null) {
            throw new TokenException(TokenError.INVALID_REQUEST, "Client authentication method is required");
        }
    }

    private void requireParameter(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new TokenException(TokenError.INVALID_REQUEST, name + " is required");
        }
    }

    private void authenticateClient(RegisteredClient client, TokenInput input) {
        if (client.getAuthenticationMethod() != input.authenticationMethod()) {
            throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
        }

        switch (input.authenticationMethod()) {
            case NONE -> {
                if (client.getType() != ClientType.PUBLIC || input.clientSecret() != null) {
                    throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
                }
            }
            case CLIENT_SECRET_BASIC -> {
                if (input.clientSecret() == null || client.getClientSecretHash() == null
                        || (client.getClientSecretExpiresAt() != null
                            && !client.getClientSecretExpiresAt().isAfter(Instant.now()))
                        || !passwordEncoder.matches(input.clientSecret(), client.getClientSecretHash())) {
                    throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
                }
            }
        }
    }

    private void validateGrant(AuthorizationCodeGrant grant, TokenInput input, RegisteredClient client) {
        if (!grant.expiresAt().isAfter(Instant.now())) {
            throw new TokenException(TokenError.INVALID_GRANT, "Authorization code has expired");
        }
        if (!grant.clientId().equals(client.getClientId())
                || !grant.redirectUri().toString().equals(input.redirectUri())) {
            throw new TokenException(TokenError.INVALID_GRANT,
                    "Authorization code does not match the client or redirect_uri");
        }
        if (!client.getScopes().containsAll(grant.scopes())) {
            throw new TokenException(TokenError.INVALID_GRANT,
                    "Granted scopes are no longer permitted for this client");
        }
    }

    private void validateCodeVerifier(String verifier, AuthorizationCodeGrant grant) {
        if (!CODE_VERIFIER_PATTERN.matcher(verifier).matches() || grant.codeChallengeMethod() != CodeChallengeMethod.S256) {
            throw new TokenException(TokenError.INVALID_GRANT, "Invalid PKCE verifier");
        }

        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(verifier));
        if (!MessageDigest.isEqual(challenge.getBytes(StandardCharsets.US_ASCII),
                grant.codeChallenge().getBytes(StandardCharsets.US_ASCII))) {
            throw new TokenException(TokenError.INVALID_GRANT, "Invalid PKCE verifier");
        }
    }

    private byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new InvalidConfigurationException("SHA-256 is required to exchange authorization codes");
        }
    }
}
