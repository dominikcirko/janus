package janus.auth.oauth2.token.application.port.usecase.model;

import java.util.Set;

public record TokenOutput(String accessToken, String tokenType, long expiresIn, Set<String> scopes, String refreshToken) {
    public TokenOutput {
        scopes = Set.copyOf(scopes);
    }
}
