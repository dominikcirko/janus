package janus.common;

import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.TenantIssuerClient;
import janus.common.tenancy.TenantRoleClient;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.stream.Stream;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_AUDIENCE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_CLOCK_SKEW_SECONDS;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_KID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_NOW;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createClaims;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createHeader;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.signToken;
import static janus.common.testdata.JwksTestDataFactory.ALGORITHM_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.COORDINATE_BYTES;
import static janus.common.testdata.JwksTestDataFactory.CURVE_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.JWKS_URI;
import static janus.common.testdata.JwksTestDataFactory.KEY_ID_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.KEY_TYPE_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.OPERATIONS_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.OTHER_KID;
import static janus.common.testdata.JwksTestDataFactory.USE_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.X_COORDINATE_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.Y_COORDINATE_PROPERTY;
import static janus.common.testdata.JwksTestDataFactory.createJwk;
import static janus.common.testdata.JwksTestDataFactory.createJwks;
import static janus.common.testdata.JwksTestDataFactory.createSigningKeyPair;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
public class JwksKeyProviderIntegrationTest {

    private static final String JSON_NULL = "null";
    private static final String JSON_NUMBER = "42";
    private static final String JSON_EMPTY_ARRAY = "[]";
    private static final String JSON_EMPTY_OBJECT = "{}";
    private static final String JSON_EMPTY_STRING = "\"\"";
    private static final String JSON_BLANK_STRING = "\" \"";
    private static final String UNKNOWN_KEY_MESSAGE = "Unknown signing key";
    private static final String INVALID_OPERATIONS_MESSAGE = "Invalid JWK key_ops";
    private static final String INVALID_OPERATION_TYPE_MESSAGE = "JWK key_ops must contain strings";
    private static final String MISSING_COORDINATES_MESSAGE = "EC JWK requires x and y";
    private static final String INVALID_COORDINATE_LENGTH_MESSAGE = "P-256 coordinates must each be 32 bytes";
    private static final String INVALID_KEY_MESSAGE = "Invalid EC signing key";
    private static final int SHORT_COORDINATE_BYTES = COORDINATE_BYTES - 1;
    private static final int LONG_COORDINATE_BYTES = COORDINATE_BYTES + 1;
    private static final int HEX_RADIX = 16;
    private static final String RFC_X_COORDINATE = "MKBCTNIcKUSDii11ySs3526iDZ8AiTo7Tu6KPAqv7D4";

    /**
     * The published Y coordinate has its high bit set, exposing signed-integer decoding.
     *
     * @see <a href="https://www.rfc-editor.org/rfc/rfc7517.html#appendix-A.1">RFC 7517, Appendix A.1</a>
     */
    private static final String RFC_Y_COORDINATE = "4Etl6SRW2YiLUrN5vfvVHuhp7x8PxltmWWlbbM4IFyM";
    private static final BigInteger RFC_Y_VALUE =
            new BigInteger("e04b65e92456d9888b52b379bdfbd51ee869ef1f0fc65b6659695b6cce081723", HEX_RADIX);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static KeyPair signingKeyPair;
    private static ECPublicKey publicKey;
    private static ECPublicKey otherPublicKey;

    @Mock
    private TenantIssuerClient tenantIssuerClientMock;
    @Mock
    private TenantRoleClient tenantRoleClientMock;

    private MockedStatic<Instant> instantMock;
    private MockRestServiceServer server;
    private JwksKeyProvider provider;
    private ObjectNode jwk;

    @BeforeAll
    static void setUpKeys() throws Exception {
        signingKeyPair = createSigningKeyPair();
        publicKey = (ECPublicKey) signingKeyPair.getPublic();
        otherPublicKey = (ECPublicKey) createSigningKeyPair().getPublic();
    }

    @BeforeEach
    void setUp() {
        jwk = createJwk(TEST_KID, publicKey);
        var now = TEST_NOW;
        instantMock = mockStatic(Instant.class, CALLS_REAL_METHODS);
        instantMock.when(Instant::now).thenReturn(now);
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new JwksKeyProvider(builder.build(), JWKS_URI);
    }

    @AfterEach
    void tearDown() {
        try {
            server.verify();
        } finally {
            instantMock.close();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void testWhenKidMissing_thenRejectBeforeHttpLookup(String kid) {
        var exception = assertThrows(InvalidAccessTokenException.class, () -> provider.getKey(kid));

        assertEquals("kid must be present", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {JSON_EMPTY_OBJECT, "{\"alg\":\"ES256\"}", "{\"use\":\"sig\"}",
            "{\"key_ops\":[\"verify\"]}", "{\"alg\":\"ES256\",\"use\":\"sig\",\"key_ops\":[\"verify\"]}"})
    void testWhenVerificationMetadataValidOrAbsent_thenReturnPublicKey(String metadata) {
        jwk.setAll((ObjectNode) OBJECT_MAPPER.readTree(metadata));
        expectKeys(jwk);

        assertEquals(publicKey, provider.getKey(TEST_KID));
    }

    @Test
    void testWhenMultipleSigningKeysReturned_thenSelectExactKid() {
        expectKeys(createJwk(OTHER_KID, otherPublicKey), jwk);

        assertEquals(publicKey, provider.getKey(TEST_KID));
        assertEquals(otherPublicKey, provider.getKey(OTHER_KID));
        var uppercaseKid = TEST_KID.toUpperCase(Locale.ROOT);
        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> provider.getKey(uppercaseKid));
        assertEquals(UNKNOWN_KEY_MESSAGE, exception.getMessage());
    }

    @Test
    void testWhenCoordinateHighBitSet_thenDecodeUnsignedValue() {
        jwk.put(X_COORDINATE_PROPERTY, RFC_X_COORDINATE);
        jwk.put(Y_COORDINATE_PROPERTY, RFC_Y_COORDINATE);
        expectKeys(jwk);

        assertEquals(RFC_Y_VALUE, provider.getKey(TEST_KID).getW().getAffineY());
    }

    @Test
    void testWhenKeyFetchedFromJwks_thenVerifyRealSignedAccessToken() throws Exception {
        expectKeys(jwk);
        when(tenantIssuerClientMock.getIssuer(TEST_TENANT_ID)).thenReturn(TEST_ISSUER);
        var verifier = new AccessTokenVerifier(OBJECT_MAPPER, TEST_CLOCK_SKEW_SECONDS,
                provider, TEST_AUDIENCE, tenantIssuerClientMock, tenantRoleClientMock);
        var token = signToken(createHeader(), createClaims(), signingKeyPair.getPrivate());

        assertEquals(createVerifiedAccessToken(), verifier.verify(token));
    }

    @ParameterizedTest
    @MethodSource("unsupportedMetadata")
    void testWhenKeyNotPermittedForEs256Verification_thenIgnoreIt(String property, String json) {
        var unsupported = createJwk(OTHER_KID, otherPublicKey);
        if (json == null) {
            unsupported.remove(property);
        } else {
            unsupported.set(property, OBJECT_MAPPER.readTree(json));
        }
        expectKeys(unsupported, jwk);

        assertEquals(publicKey, provider.getKey(TEST_KID));
        var exception = assertThrows(InvalidAccessTokenException.class, () -> provider.getKey(OTHER_KID));
        assertEquals(UNKNOWN_KEY_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {JSON_NULL, JSON_EMPTY_ARRAY, JSON_EMPTY_OBJECT, "{\"keys\":null}", "{\"keys\":{}}"})
    void testWhenJwksDocumentInvalid_thenRejectResponse(String response) {
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(TEST_KID));

        assertEquals("JWKS response must contain a keys array", exception.getMessage());
    }

    @Test
    void testWhenJwksResponseEmpty_thenRejectResponse() {
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET)).andRespond(withSuccess());

        var exception = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(TEST_KID));

        assertEquals("Empty JWKS response", exception.getMessage());
    }

    @Test
    void testWhenJwksJsonMalformed_thenRejectResponse() {
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{", MediaType.APPLICATION_JSON));

        assertThrows(RestClientException.class, () -> provider.getKey(TEST_KID));
    }

    @Test
    void testWhenKeySetEmpty_thenRejectUnknownKey() {
        expectKeys();

        var exception = assertThrows(InvalidAccessTokenException.class, () -> provider.getKey(TEST_KID));

        assertEquals(UNKNOWN_KEY_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidSigningKeyIds")
    void testWhenSigningKeyIdInvalid_thenRejectKeySet(String json) {
        if (json == null) {
            jwk.remove(KEY_ID_PROPERTY);
        } else {
            jwk.set(KEY_ID_PROPERTY, OBJECT_MAPPER.readTree(json));
        }
        expectKeys(jwk);

        var exception = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(TEST_KID));

        assertEquals("Signing JWK is missing kid", exception.getMessage());
    }

    @Test
    void testWhenSigningKeyIdDuplicated_thenRejectAmbiguousKeySet() {
        expectKeys(jwk, createJwk(TEST_KID, otherPublicKey));

        var exception = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(TEST_KID));

        assertEquals("Duplicate signing-key kid", exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("malformedOperations")
    void testWhenKeyOperationsMalformed_thenRejectKeySet(String json, String message) {
        jwk.set(OPERATIONS_PROPERTY, OBJECT_MAPPER.readTree(json));
        expectKeys(jwk);

        var exception = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(TEST_KID));

        assertEquals(message, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidCoordinates")
    void testWhenCoordinateMalformed_thenRejectKey(String property, String json, String message) {
        if (json == null) {
            jwk.remove(property);
        } else {
            jwk.set(property, OBJECT_MAPPER.readTree(json));
        }
        expectKeys(jwk);

        var exception = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(TEST_KID));

        assertEquals(message, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidCoordinateLengths")
    void testWhenCoordinateNot32Bytes_thenRejectKey(String property, int length) {
        jwk.put(property, Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[length]));
        expectKeys(jwk);

        var exception = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(TEST_KID));

        assertEquals(INVALID_COORDINATE_LENGTH_MESSAGE, exception.getMessage());
    }

    private void expectKeys(ObjectNode... keys) {
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(OBJECT_MAPPER.writeValueAsString(createJwks(keys)), MediaType.APPLICATION_JSON));
    }

    private static Stream<Arguments> unsupportedMetadata() {
        return Stream.of(
                Arguments.of(KEY_TYPE_PROPERTY, null), Arguments.of(KEY_TYPE_PROPERTY, "\"RSA\""),
                Arguments.of(CURVE_PROPERTY, null), Arguments.of(CURVE_PROPERTY, "\"P-384\""),
                Arguments.of(ALGORITHM_PROPERTY, JSON_NULL), Arguments.of(ALGORITHM_PROPERTY, "\"RS256\""),
                Arguments.of(USE_PROPERTY, JSON_NULL), Arguments.of(USE_PROPERTY, "\"enc\""),
                Arguments.of(OPERATIONS_PROPERTY, JSON_EMPTY_ARRAY), Arguments.of(OPERATIONS_PROPERTY, "[\"sign\"]"));
    }

    private static Stream<String> invalidSigningKeyIds() {
        return Stream.of(null, JSON_NULL, JSON_EMPTY_STRING, JSON_BLANK_STRING, JSON_NUMBER);
    }

    private static Stream<Arguments> malformedOperations() {
        return Stream.of(Arguments.of(JSON_NULL, INVALID_OPERATIONS_MESSAGE),
                Arguments.of(JSON_NUMBER, INVALID_OPERATIONS_MESSAGE),
                Arguments.of("\"verify\"", INVALID_OPERATIONS_MESSAGE),
                Arguments.of("[\"verify\",42]", INVALID_OPERATION_TYPE_MESSAGE));
    }

    private static Stream<Arguments> invalidCoordinates() {
        return Stream.of(X_COORDINATE_PROPERTY, Y_COORDINATE_PROPERTY).flatMap(property -> Stream.of(
                Arguments.of(property, null, MISSING_COORDINATES_MESSAGE),
                Arguments.of(property, JSON_NULL, MISSING_COORDINATES_MESSAGE),
                Arguments.of(property, JSON_NUMBER, MISSING_COORDINATES_MESSAGE),
                Arguments.of(property, "\"***\"", INVALID_KEY_MESSAGE),
                Arguments.of(property, JSON_EMPTY_STRING, INVALID_COORDINATE_LENGTH_MESSAGE)));
    }

    private static Stream<Arguments> invalidCoordinateLengths() {
        return Stream.of(X_COORDINATE_PROPERTY, Y_COORDINATE_PROPERTY).flatMap(property -> Stream.of(
                Arguments.of(property, SHORT_COORDINATE_BYTES), Arguments.of(property, LONG_COORDINATE_BYTES)));
    }
}
