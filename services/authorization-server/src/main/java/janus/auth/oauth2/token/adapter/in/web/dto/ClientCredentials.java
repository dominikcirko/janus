package janus.auth.oauth2.token.adapter.in.web.dto;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;

public record ClientCredentials(
        String clientId,
        String clientSecret,
        ClientAuthenticationMethod authenticationMethod
) {}
