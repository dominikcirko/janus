package janus.auth.oauth2.token.testdata;

import janus.auth.oauth2.token.application.port.usecase.model.RefreshToken;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshTokenGrant;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_SCOPE;

public final class RefreshTokenTestDataFactory {

    public static final Instant TEST_NOW = Instant.parse("2026-12-09T00:00:00Z");
    public static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID TEST_FAMILY_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    public static final String TEST_AUDIENCE = "janus-api";
    public static final String WRITE_SCOPE = "calendar:write";
    public static final Set<String> GRANTED_SCOPES = Set.of(TEST_SCOPE, WRITE_SCOPE);
    public static final Duration TOKEN_LIFETIME = Duration.parse("P30D");
    public static final Duration FAMILY_LIFETIME = Duration.parse("P90D");
    public static final Instant PAST = TEST_NOW.minus(Duration.parse("PT1S"));

    private RefreshTokenTestDataFactory() {
    }

    public static RefreshTokenGrant createGrantWithClientId(String clientId) {
        return new RefreshTokenGrant(TEST_USER_ID, clientId, TEST_AUDIENCE,
                GRANTED_SCOPES, TEST_NOW.plus(FAMILY_LIFETIME));
    }

    public static RefreshTokenGrant createGrantWithExpiry(Instant expiry) {
        return new RefreshTokenGrant(TEST_USER_ID, TEST_CLIENT_ID, TEST_AUDIENCE, GRANTED_SCOPES, expiry);
    }

    public static RefreshToken createToken(String hash, RefreshTokenGrant grant) {
        var expiry = TEST_NOW.plus(TOKEN_LIFETIME);
        if (expiry.isAfter(grant.expiresAt())) {
            expiry = grant.expiresAt();
        }
        return new RefreshToken(hash, TEST_FAMILY_ID, grant, expiry, null, null);
    }

    public static RefreshToken createTokenWithExpiry(String hash, Instant expiry) {
        return new RefreshToken(hash, TEST_FAMILY_ID, createGrantWithClientId(TEST_CLIENT_ID), expiry, null, null);
    }

    public static RefreshToken createConsumedToken(String hash, Instant expiry) {
        return new RefreshToken(hash, TEST_FAMILY_ID, createGrantWithClientId(TEST_CLIENT_ID), expiry, PAST, null);
    }

    public static RefreshToken createRevokedToken(String hash) {
        return new RefreshToken(hash, TEST_FAMILY_ID, createGrantWithClientId(TEST_CLIENT_ID),
                TEST_NOW.plus(TOKEN_LIFETIME), null, PAST);
    }
}
