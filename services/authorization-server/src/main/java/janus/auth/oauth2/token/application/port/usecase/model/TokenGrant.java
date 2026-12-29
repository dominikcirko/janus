package janus.auth.oauth2.token.application.port.usecase.model;

import java.util.Set;
import java.util.UUID;

public record TokenGrant(UUID userId, String audience, Set<String> scopes, String refreshToken, UUID targetTenantId) {
    public TokenGrant(UUID userId, String audience, Set<String> scopes, String refreshToken) {
        this(userId, audience, scopes, refreshToken, null);
    }

    public TokenGrant {
        scopes = Set.copyOf(scopes);
    }
}
