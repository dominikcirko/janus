package janus.auth.oauth2.authorization.application.port.usecase.model;

import janus.auth.oauth2.common.type.CodeChallengeMethod;

import java.net.URI;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record AuthorizationCodeGrant(
        UUID attemptId,
        String codeHash,
        UUID userId,
        String clientId,
        URI redirectUri,
        Set<String> scopes,
        String codeChallenge,
        CodeChallengeMethod codeChallengeMethod,
        Instant expiresAt
) {
    public AuthorizationCodeGrant {
        scopes = Set.copyOf(scopes);
    }
}
