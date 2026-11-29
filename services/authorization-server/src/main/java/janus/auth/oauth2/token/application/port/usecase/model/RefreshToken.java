package janus.auth.oauth2.token.application.port.usecase.model;

import java.time.Instant;
import java.util.UUID;

public record RefreshToken(
        String tokenHash,
        UUID familyId,
        RefreshTokenGrant grant,
        Instant expiresAt,
        Instant consumedAt,
        Instant revokedAt
) {}
