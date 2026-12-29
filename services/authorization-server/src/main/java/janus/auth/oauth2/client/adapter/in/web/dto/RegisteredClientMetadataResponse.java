package janus.auth.oauth2.client.adapter.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;

import java.util.Set;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RegisteredClientMetadataResponse(
        @JsonProperty("client_id")
        String clientId,

        @JsonProperty("client_type")
        ClientType type,

        @JsonProperty("client_status")
        ClientStatus status,

        @JsonProperty("redirect_uris")
        Set<String> redirectUris,

        @JsonProperty("token_endpoint_auth_method")
        ClientAuthenticationMethod tokenEndpointAuthMethod,

        @JsonProperty("grant_types")
        Set<GrantType> grantTypes,

        @JsonProperty("response_types")
        Set<ResponseType> responseTypes,

        @JsonProperty("client_name")
        String clientName,

        @JsonProperty("client_uri")
        String clientUri,

        String scope,
        String description
) {
}
