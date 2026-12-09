package janus.auth.oauth2.testdata;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshTokenGrant;
import janus.common.security.authorization.JanusApiScope;

import java.net.URI;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public final class OAuthPersistenceTestDataFactory {

    public static final Set<String> SCOPES = Set.of(
            JanusApiScope.USERS_READ.value(), JanusApiScope.PASSWORDS_CHANGE.value());
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String CLIENT_ID = "persistence-test-client";
    private static final String AUDIENCE = "janus-api";
    private static final URI REDIRECT_URI = URI.create("https://client.example/callback");
    private static final String CODE_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final int HASH_REPETITIONS = 2;

    private OAuthPersistenceTestDataFactory() {}

    public static String newHash() {
        return UUID.randomUUID().toString().replace("-", "").repeat(HASH_REPETITIONS);
    }

    public static AuthorizationCodeGrant createCode(UUID attemptId, String hash, Set<String> scopes, Instant expiresAt) {
        return new AuthorizationCodeGrant(attemptId, hash, USER_ID, CLIENT_ID, REDIRECT_URI,
                scopes, CODE_CHALLENGE, CodeChallengeMethod.S256, expiresAt);
    }

    public static RefreshTokenGrant createRefreshGrant(Set<String> scopes, Instant expiresAt) {
        return new RefreshTokenGrant(USER_ID, CLIENT_ID, AUDIENCE, scopes, expiresAt);
    }
}
