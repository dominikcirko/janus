package janus.auth.oauth2.authorization.adapter.in.web;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationInput;
import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.ResponseType;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

final class AuthorizationBrowserTestDataFactory {

    static final UUID TENANT_ID = UUID.fromString("f830083f-48f7-4518-bb84-fbdf460c396c");
    static final UUID USER_ID = UUID.fromString("189742f6-832b-448f-878d-89ecb49a7bba");
    static final UUID OTHER_ATTEMPT_ID = UUID.fromString("11fb2813-8db6-4e31-b836-f3cd09bd08b0");
    static final String CLIENT_ID = "browser-client";
    static final URI REDIRECT_URI = URI.create("https://client.example/callback?existing=value");
    static final String SCOPE = "profile:read";
    static final String STATE = "state & return=/profile";
    static final String CODE_CHALLENGE = "browser-code-challenge";
    static final String EMAIL = "browser@example.com";
    static final String PASSWORD = "browser-password";
    static final String NO_STORE = "no-store";
    static final String ERROR_CODE_PATH = "$.error.errorCode";

    private AuthorizationBrowserTestDataFactory() {}

    static PendingAuthorization createPendingAuthorization() {
        return new PendingAuthorization(TENANT_ID, CLIENT_ID, REDIRECT_URI, Set.of(SCOPE), CODE_CHALLENGE,
                CodeChallengeMethod.S256, STATE);
    }

    static AuthorizationInput createAuthorizationInput() {
        return new AuthorizationInput(ResponseType.CODE.value(), CLIENT_ID, REDIRECT_URI.toString(), SCOPE, STATE,
                CODE_CHALLENGE, CodeChallengeMethod.S256.value());
    }
}
