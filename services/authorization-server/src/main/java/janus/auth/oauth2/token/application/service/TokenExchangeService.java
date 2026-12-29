package janus.auth.oauth2.token.application.service;

import janus.auth.properties.TokenExchangeProperties;
import janus.auth.properties.DashboardLoginProperties;
import janus.auth.jose.jwt.application.port.in.usecase.TokenServiceUseCase;
import janus.auth.jose.jwt.domain.model.TokenIssuanceContext;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.authorization.application.service.UserScopeValidator;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.port.out.ClientTenantLookup;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.application.port.out.TenantIssuerLookup;
import janus.auth.oauth2.token.application.port.out.TenantAccessVerifier;
import janus.auth.oauth2.token.application.port.usecase.RefreshTokenUseCase;
import janus.auth.oauth2.token.application.port.usecase.TokenExchangeUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.TokenGrant;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.security.token.VerifiedAccessToken;
import lombok.RequiredArgsConstructor;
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
import java.util.HashSet;
import java.util.Optional;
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

    private final TokenClientAuthenticator clientAuthenticator;
    private final ClientTenantResolver clientTenantResolver;
    private final AuthorizationCodeRepository authorizationCodeRepository;
    private final RefreshTokenUseCase refreshTokenService;
    private final TokenServiceUseCase tokenService;
    private final TenantIssuerLookup tenantIssuerLookup;
    private final UserScopeValidator userScopeValidator;
    private final TokenExchangeProperties properties;
    private final PlatformTransactionManager transactionManager;
    private final DashboardLoginProperties dashboardProperties;
    private final ClientTenantLookup clientTenantLookup;
    private final TenantAccessVerifier tenantAccessVerifier;

    @Override
    public TokenOutput selectTenant(UUID userId, UUID tenantId) {
        if (userId == null || tenantId == null) {
            throw new InvalidRequestException("User and tenant IDs are required");
        }
        if (!tenantAccessVerifier.hasAccess(tenantId, userId)) {
            throw new ForbiddenException("An active tenant membership is required");
        }
        String clientId = dashboardProperties.clientId();
        var accountTenant = clientTenantLookup.findTenantIdByClientId(clientId)
                .orElseThrow(() -> new InvalidConfigurationException("Dashboard OAuth client is not registered"));
        var scopes = new HashSet<>(userScopeValidator.allowedScopes(tenantId, userId));
        scopes.add(DashboardLoginProperties.ACCESS_SCOPE);
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return TenantContext.callWithTenant(accountTenant, () -> transaction.execute(_ -> {
            var client = clientAuthenticator.authenticate(clientId, null, ClientAuthenticationMethod.NONE);
            if (!client.getScopes().contains(DashboardLoginProperties.ACCESS_SCOPE)
                    || !client.getGrantTypes().contains(GrantType.REFRESH_TOKEN)) {
                throw new InvalidConfigurationException("Dashboard OAuth client does not support tenant selection");
            }
            String refreshToken = refreshTokenService.issueForTenant(userId, client, scopes, tenantId);
            return signTokens(new TokenGrant(userId, properties.audience(), scopes, refreshToken, tenantId), client);
        }));
    }

    @Override
    public TokenOutput exchange(TokenInput input) {
        GrantType grantType = validateRequest(input);

        UUID tenantId;
        try {
            tenantId = clientTenantResolver.resolveClientTenant(input.clientId());
        } catch (InvalidRequestException _) {
            throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
        }

        var transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // hibernate needs the tenant before the transaction opens its session.
        Optional<TokenOutput> result = TenantContext.callWithTenant(tenantId,
                () -> transaction.execute(_ -> exchangeForTenant(input, grantType)));

        // Report invalid grants after commit so the error cannot roll back family revocation.
        return result.orElseThrow(() -> new TokenException(TokenError.INVALID_GRANT, "Refresh token is no longer valid"));
    }

    private Optional<TokenOutput> exchangeForTenant(TokenInput input, GrantType grantType) {
        RegisteredClient client = clientAuthenticator.authenticate(
                input.clientId(), input.clientSecret(), input.authenticationMethod());
        if (!client.getGrantTypes().contains(grantType)) {
            throw new TokenException(TokenError.UNAUTHORIZED_CLIENT,
                    "Client is not authorized to use the requested grant type");
        }

        Optional<TokenGrant> grant = switch (grantType) {
            case AUTHORIZATION_CODE -> Optional.of(exchangeAuthorizationCode(input, client));
            case REFRESH_TOKEN -> refreshTokenService.rotate(input.refreshToken(), input.scope(), client);
            default -> throw new TokenException(TokenError.UNSUPPORTED_GRANT_TYPE, "Unsupported grant type");
        };
        return grant.map(approvedGrant -> issueTokens(approvedGrant, client, grantType));
    }

    private TokenGrant exchangeAuthorizationCode(TokenInput input, RegisteredClient client) {
        String codeHash = HexFormat.of().formatHex(sha256(input.code()));
        AuthorizationCodeGrant grant = authorizationCodeRepository.findByCodeHash(codeHash)
                .orElseThrow(() -> new TokenException(TokenError.INVALID_GRANT,
                        "Authorization code is invalid or already consumed"));
        validateGrant(grant, input, client);
        validateCodeVerifier(input.codeVerifier(), grant);

        if (!authorizationCodeRepository.markConsumedIfValid(codeHash, Instant.now())) {
            throw new TokenException(TokenError.INVALID_GRANT,
                    "Authorization code has expired or was already consumed");
        }

        String refreshToken = refreshTokenService.issueInitial(grant.userId(), client, grant.scopes());
        return new TokenGrant(grant.userId(), properties.audience(), grant.scopes(), refreshToken);
    }

    private TokenOutput issueTokens(TokenGrant grant, RegisteredClient client, GrantType grantType) {
        UUID accessTenant = grant.targetTenantId() == null ? TenantContext.currentTenantId() : grant.targetTenantId();
        if (grant.targetTenantId() != null && !dashboardProperties.clientId().equals(client.getClientId())) {
            throw new TokenException(TokenError.INVALID_GRANT, "Invalid tenant refresh grant");
        }
        try {
            if (userScopeValidator.exceedsAllowedScopes(accessTenant, grant.userId(), grant.scopes())) {
                var error = grantType == GrantType.REFRESH_TOKEN ? TokenError.INVALID_SCOPE : TokenError.INVALID_GRANT;
                throw new TokenException(error, "Requested scopes exceed the user's current permissions");
            }
        } catch (InvalidRequestException ex) {
            throw new TokenException(TokenError.INVALID_GRANT, ex.getMessage());
        }
        return signTokens(grant, client);
    }

    private TokenOutput signTokens(TokenGrant grant, RegisteredClient client) {
        UUID accessTenant = grant.targetTenantId() == null ? TenantContext.currentTenantId() : grant.targetTenantId();
        String issuer = tenantIssuerLookup.getIssuer(accessTenant);
        Map<String, Object> claims = grant.targetTenantId() == null ? Map.of()
                : Map.of(VerifiedAccessToken.MEMBERSHIP_REQUIRED_CLAIM, true);
        var context = new TokenIssuanceContext(issuer, grant.userId().toString(),
                grant.audience(), properties.accessTokenLifetime(), claims);
        String accessToken = grant.targetTenantId() == null
                ? tokenService.issueAccessJwt(context, client.getClientId(), grant.scopes())
                : tokenService.issueAccessJwt(context, client.getClientId(), grant.scopes(), accessTenant);
        return new TokenOutput(accessToken, "Bearer", properties.accessTokenLifetime().toSeconds(),
                grant.scopes(), grant.refreshToken());
    }

    private GrantType validateRequest(TokenInput input) {
        if (input == null) {
            throw new TokenException(TokenError.INVALID_REQUEST, "Token request is required");
        }
        requireParameter(input.grantType(), "grant_type");
        requireParameter(input.clientId(), "client_id");
        if (input.authenticationMethod() == null) {
            throw new TokenException(TokenError.INVALID_REQUEST, "Client authentication method is required");
        }

        if (GrantType.AUTHORIZATION_CODE.value().equals(input.grantType())) {
            requireParameter(input.code(), "code");
            requireParameter(input.redirectUri(), "redirect_uri");
            requireParameter(input.codeVerifier(), "code_verifier");
            return GrantType.AUTHORIZATION_CODE;
        }
        if (GrantType.REFRESH_TOKEN.value().equals(input.grantType())) {
            requireParameter(input.refreshToken(), "refresh_token");
            return GrantType.REFRESH_TOKEN;
        }
        throw new TokenException(TokenError.UNSUPPORTED_GRANT_TYPE, "Unsupported grant type");
    }

    private void requireParameter(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new TokenException(TokenError.INVALID_REQUEST, name + " is required");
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
        } catch (NoSuchAlgorithmException _) {
            throw new InvalidConfigurationException("SHA-256 is required to exchange authorization codes");
        }
    }
}
