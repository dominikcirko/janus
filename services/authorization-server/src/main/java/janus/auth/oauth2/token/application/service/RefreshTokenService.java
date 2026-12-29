package janus.auth.oauth2.token.application.service;

import janus.auth.properties.TokenExchangeProperties;
import janus.auth.oauth2.token.application.port.out.TenantAccessVerifier;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.application.port.out.RefreshTokenRepository;
import janus.auth.oauth2.token.application.port.usecase.RefreshTokenUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshToken;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshTokenGrant;
import janus.auth.oauth2.token.application.port.usecase.model.TokenGrant;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class RefreshTokenService implements RefreshTokenUseCase {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int REFRESH_TOKEN_SIZE_BYTES = 32;

    /**
     * Accepts OAuth scope names separated by single spaces.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-3.3">RFC 6749, Section 3.3</a>
     */
    private static final Pattern OAUTH_SCOPE_PATTERN = Pattern.compile(
            "[\\x21\\x23-\\x5B\\x5D-\\x7E]+(?: [\\x21\\x23-\\x5B\\x5D-\\x7E]+)*+"
    );

    private final RefreshTokenRepository repository;
    private final TokenExchangeProperties properties;
    private final TenantAccessVerifier tenantAccessVerifier;

    @Override
    public String issueInitial(UUID userId, RegisteredClient client, Set<String> scopes) {
        return issueForTenant(userId, client, scopes, null);
    }

    @Override
    public String issueForTenant(UUID userId, RegisteredClient client, Set<String> scopes, UUID targetTenantId) {
        if (!client.getGrantTypes().contains(GrantType.REFRESH_TOKEN)) {
            return null;
        }
        Instant now = Instant.now();
        Instant familyExpiresAt = now.plus(properties.refreshTokenFamilyLifetime());
        var grant = new RefreshTokenGrant(userId, client.getClientId(), properties.audience(), scopes,
                familyExpiresAt, targetTenantId);
        UUID familyId = repository.createFamily(grant);
        return issueToken(familyId, familyExpiresAt, now);
    }

    @Override
    public Optional<TokenGrant> rotate(String refreshToken, String scope, RegisteredClient client) {
        String tokenHash = hash(refreshToken);
        RefreshToken token = repository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new TokenException(TokenError.INVALID_GRANT, "Invalid refresh token"));
        RefreshTokenGrant grant = token.grant();
        if (!grant.clientId().equals(client.getClientId())) {
            throw new TokenException(TokenError.INVALID_GRANT, "Refresh token does not belong to the client");
        }

        Instant now = Instant.now();
        if (token.revokedAt() != null || !grant.expiresAt().isAfter(now)) {
            throw new TokenException(TokenError.INVALID_GRANT, "Refresh token family is revoked or expired");
        }
        if (token.consumedAt() != null) {
            repository.revokeFamily(token.familyId(), now);
            return Optional.empty();
        }
        if (grant.targetTenantId() != null
                && !tenantAccessVerifier.hasAccess(grant.targetTenantId(), grant.userId())) {
            repository.revokeFamily(token.familyId(), now);
            return Optional.empty();
        }
        if (!token.expiresAt().isAfter(now)) {
            throw new TokenException(TokenError.INVALID_GRANT, "Refresh token has expired");
        }

        Set<String> scopes = validateScopes(scope, grant.scopes(), client, grant.targetTenantId() != null);
        if (!repository.markConsumed(tokenHash, now)) {
            throw new TokenException(TokenError.INVALID_GRANT, "Refresh token no longer exists");
        }
        String replacement = issueToken(token.familyId(), grant.expiresAt(), now);
        return Optional.of(new TokenGrant(grant.userId(), grant.audience(), scopes, replacement, grant.targetTenantId()));
    }

    @Override
    public void revoke(String refreshToken, RegisteredClient client) {
        repository.findByTokenHashForUpdate(hash(refreshToken)).ifPresent(token -> {
            if (!token.grant().clientId().equals(client.getClientId())) {
                throw new TokenException(TokenError.INVALID_CLIENT, "Token does not belong to the client");
            }
            repository.revokeFamily(token.familyId(), Instant.now());
        });
    }

    private Set<String> validateScopes(String scope, Set<String> grantedScopes, RegisteredClient client,
                                       boolean tenantSelection) {
        Set<String> scopes = grantedScopes;
        if (scope != null) {
            if (!OAUTH_SCOPE_PATTERN.matcher(scope).matches()) {
                throw new TokenException(TokenError.INVALID_SCOPE, "Invalid scope syntax");
            }
            scopes = Set.copyOf(Arrays.asList(scope.split(" ")));
        }
        if (!grantedScopes.containsAll(scopes) || (!tenantSelection && !client.getScopes().containsAll(scopes))) {
            throw new TokenException(TokenError.INVALID_SCOPE, "Requested scopes exceed the permissions granted to the client");
        }
        return scopes;
    }

    private String issueToken(UUID familyId, Instant familyExpiresAt, Instant now) {
        byte[] randomBytes = new byte[REFRESH_TOKEN_SIZE_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        Instant expiresAt = now.plus(properties.refreshTokenLifetime());
        if (expiresAt.isAfter(familyExpiresAt)) {
            expiresAt = familyExpiresAt;
        }
        repository.saveToken(familyId, hash(token), expiresAt);
        return token;
    }

    private String hash(String token) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException _) {
            throw new InvalidConfigurationException("SHA-256 is required to store refresh tokens");
        }
    }
}
