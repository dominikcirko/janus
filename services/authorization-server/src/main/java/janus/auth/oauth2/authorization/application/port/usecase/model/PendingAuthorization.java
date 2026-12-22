package janus.auth.oauth2.authorization.application.port.usecase.model;

import janus.auth.oauth2.common.type.CodeChallengeMethod;

import java.io.Serializable;
import java.net.URI;
import java.util.Set;
import java.util.UUID;

public record PendingAuthorization(
        UUID tenantId,
        String clientId,
        URI redirectUri,
        Set<String> requestedScopes,
        String codeChallenge,
        CodeChallengeMethod codeChallengeMethod,
        String state
) implements Serializable {
    public PendingAuthorization {requestedScopes = Set.copyOf(requestedScopes);}
}
