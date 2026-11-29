package janus.auth.oauth2.token.application.port.usecase.model;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;

public record TokenInput(
        String grantType,
        String code,
        String redirectUri,
        String codeVerifier,
        String clientId,
        String clientSecret,
        ClientAuthenticationMethod authenticationMethod,
        String refreshToken,
        String scope
) {}
