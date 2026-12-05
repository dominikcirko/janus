package janus.auth.oauth2.token.application.port.usecase.model;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;

public record TokenRevocationInput(
        String token,
        String tokenTypeHint,
        String clientId,
        String clientSecret,
        ClientAuthenticationMethod authenticationMethod
) {}
