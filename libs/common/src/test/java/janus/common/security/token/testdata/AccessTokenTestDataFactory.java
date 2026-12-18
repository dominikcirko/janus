package janus.common.security.token.testdata;

import janus.common.security.token.VerifiedAccessToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

public final class AccessTokenTestDataFactory {

    private static final String JWT_SEPARATOR = ".";

    public static final String TEST_KID = "test-signing-key";
    public static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    public static final String TEST_ISSUER = "https://tenant.example.com";
    public static final String TEST_SUBJECT = "00000000-0000-0000-0000-000000000003";
    public static final UUID TEST_USER_ID = UUID.fromString(TEST_SUBJECT);
    public static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    public static final String TEST_CLIENT_ID = "test-client";
    public static final String TEST_AUDIENCE = "janus-api";
    public static final Instant TEST_NOW = Instant.ofEpochSecond(1_800_000_000L);
    public static final long TEST_CLOCK_SKEW_SECONDS = 30;

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private AccessTokenTestDataFactory() {
    }

    public static VerifiedAccessToken createVerifiedAccessToken() {
        return createVerifiedAccessToken(TEST_TENANT_ID);
    }

    public static VerifiedAccessToken createVerifiedAccessToken(UUID tenantId) {
        return createVerifiedAccessToken(tenantId, TEST_SUBJECT, Set.of("users:read", "users:write"));
    }

    public static VerifiedAccessToken createVerifiedAccessToken(UUID tenantId, String subject, Set<String> scopes) {
        return new VerifiedAccessToken(TEST_ISSUER, subject, tenantId, TEST_CLIENT_ID, Set.of(TEST_AUDIENCE), scopes);
    }

    public static ObjectNode createHeader() {
        return OBJECT_MAPPER.createObjectNode()
                .put("typ", "at+jwt")
                .put("alg", "ES256")
                .put("kid", TEST_KID);
    }

    public static ObjectNode createClaims() {
        return OBJECT_MAPPER.createObjectNode()
                .put("iss", TEST_ISSUER)
                .put("sub", TEST_SUBJECT)
                .put("client_id", TEST_CLIENT_ID)
                .put("jti", "test-token-id")
                .put("aud", TEST_AUDIENCE)
                .put("tenant_id", TEST_TENANT_ID.toString())
                .put("iat", TEST_NOW.getEpochSecond() - 300)
                .put("exp", TEST_NOW.getEpochSecond() + 300)
                .put("scope", "users:read users:write");
    }

    public static String signToken(JsonNode header, JsonNode claims, PrivateKey privateKey)
            throws GeneralSecurityException {
        String signingInput = encodeJson(header) + JWT_SEPARATOR + encodeJson(claims);
        var signer = Signature.getInstance("SHA256withECDSAinP1363Format");
        signer.initSign(privateKey);
        signer.update(signingInput.getBytes(StandardCharsets.US_ASCII));

        return signingInput + JWT_SEPARATOR + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
    }

    public static String encodeJson(JsonNode value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(OBJECT_MAPPER.writeValueAsBytes(value));
    }
}
