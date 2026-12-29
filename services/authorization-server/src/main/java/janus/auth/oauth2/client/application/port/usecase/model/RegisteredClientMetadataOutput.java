package janus.auth.oauth2.client.application.port.usecase.model;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;

import java.util.Set;

public record RegisteredClientMetadataOutput(
        String clientId,
        ClientType type,
        ClientStatus status,
        Set<String> redirectUris,
        ClientAuthenticationMethod tokenEndpointAuthMethod,
        Set<GrantType> grantTypes,
        Set<ResponseType> responseTypes,
        String clientName,
        String clientUri,
        String scope,
        String description
) {
}
