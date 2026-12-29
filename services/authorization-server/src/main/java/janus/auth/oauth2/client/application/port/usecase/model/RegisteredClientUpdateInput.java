package janus.auth.oauth2.client.application.port.usecase.model;

import java.util.Set;

public record RegisteredClientUpdateInput(
        Set<String> redirectUris,
        String clientName,
        String clientUri,
        String scope,
        String description
) {
}
