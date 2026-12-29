package janus.auth.oauth2.token.application.port.usecase.model;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record RefreshTokenGrant(
        UUID userId,
        String clientId,
        String audience,
        Set<String> scopes,
        Instant expiresAt,
        UUID targetTenantId
) {
    public RefreshTokenGrant(UUID userId, String clientId, String audience, Set<String> scopes, Instant expiresAt) {
        this(userId, clientId, audience, scopes, expiresAt, null);
    }

    public RefreshTokenGrant {
        scopes = Set.copyOf(scopes);
    }
}
