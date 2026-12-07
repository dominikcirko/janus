package janus.common.security.token;

import janus.common.JwksKeyProvider;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.stream.Stream;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_AUDIENCE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_CLIENT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_CLOCK_SKEW_SECONDS;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_KID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_NOW;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_SUBJECT;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createClaims;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createHeader;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.encodeJson;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.signToken;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AccessTokenVerifierTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static KeyPair signingKeyPair;
    private static KeyPair otherSigningKeyPair;

    @Mock
    private JwksKeyProvider jwksKeyProviderMock;
    @Mock
    private TenantIssuerClient tenantIssuerClientMock;

    private MockedStatic<Instant> instantMock;
    private ObjectNode header;
    private ObjectNode claims;
    private AccessTokenVerifier accessTokenVerifier;

    @BeforeAll
    static void setUpKeys() throws Exception {
        var generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        signingKeyPair = generator.generateKeyPair();
        otherSigningKeyPair = generator.generateKeyPair();
    }

    @BeforeEach
    void setUp() {
        header = createHeader();
        claims = createClaims();
        instantMock = mockStatic(Instant.class, CALLS_REAL_METHODS);
        instantMock.when(Instant::now).thenReturn(TEST_NOW);
        accessTokenVerifier = new AccessTokenVerifier(OBJECT_MAPPER, TEST_CLOCK_SKEW_SECONDS,
                jwksKeyProviderMock, TEST_AUDIENCE, tenantIssuerClientMock);
    }

    @AfterEach
    void tearDown() {
        instantMock.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"at+jwt", "application/at+jwt"})
    void testWhenSignedAccessTokenValid_thenReturnVerifiedClaims(String type) throws Exception {
        header.put("typ", type);
        trustSigningKeyAndIssuer();
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        var result = accessTokenVerifier.verify(token);

        assertEquals(new VerifiedAccessToken(TEST_ISSUER, TEST_SUBJECT, TEST_TENANT_ID, TEST_CLIENT_ID,
                Set.of(TEST_AUDIENCE), Set.of("users:read", "users:write")), result);
        verify(jwksKeyProviderMock).getKey(TEST_KID);
        verify(tenantIssuerClientMock).getIssuer(TEST_TENANT_ID);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "a", "a.b", "a.b.c.d", ".a.b", "a..b", "a.b.",
            "*.e30.AA", "e30.*.AA", "e30.e30.*", "ew.e30.AA", "e30.ew.AA"})
    void testWhenTokenMalformed_thenRejectBeforeExternalLookups(String token) {
        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "42", "\"text\""})
    void testWhenHeaderNotObject_thenRejectToken(String json) throws Exception {
        var token = signToken(OBJECT_MAPPER.readTree(json), claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "42", "\"text\""})
    void testWhenPayloadNotObject_thenRejectToken(String json) throws Exception {
        var token = signToken(header, OBJECT_MAPPER.readTree(json), signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"typ", "alg", "kid"})
    void testWhenRequiredHeaderMissing_thenRejectToken(String name) throws Exception {
        header.remove(name);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @MethodSource("invalidHeaderClaims")
    void testWhenHeaderClaimInvalid_thenRejectToken(String name, String json) throws Exception {
        header.set(name, OBJECT_MAPPER.readTree(json));
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"iss", "sub", "client_id", "jti", "aud", "iat", "exp"})
    void testWhenRequiredClaimMissing_thenRejectToken(String name) throws Exception {
        claims.remove(name);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @MethodSource("invalidRequiredTextClaims")
    void testWhenRequiredTextClaimInvalid_thenRejectToken(String name, String json) throws Exception {
        claims.set(name, OBJECT_MAPPER.readTree(json));
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sub", "scope"})
    void testWhenPayloadChangedAfterSigning_thenRejectSignature(String name) throws Exception {
        trustSigningKey();
        var parts = signToken(header, claims, signingKeyPair.getPrivate()).split("\\.");
        claims.put(name, "tampered");
        parts[1] = encodeJson(claims);

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(String.join(".", parts)));

        assertEquals("Invalid JWT signature", exception.getMessage());
        verifyNoInteractions(tenantIssuerClientMock);
    }

    @Test
    void testWhenHeaderChangedAfterSigning_thenRejectSignature() throws Exception {
        when(jwksKeyProviderMock.getKey("other-key")).thenReturn((ECPublicKey) signingKeyPair.getPublic());
        var parts = signToken(header, claims, signingKeyPair.getPrivate()).split("\\.");
        header.put("kid", "other-key");
        parts[0] = encodeJson(header);

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(String.join(".", parts)));

        assertEquals("Invalid JWT signature", exception.getMessage());
        verifyNoInteractions(tenantIssuerClientMock);
    }

    @Test
    void testWhenTokenSignedWithDifferentKey_thenRejectSignature() throws Exception {
        trustSigningKey();
        var token = signToken(header, claims, otherSigningKeyPair.getPrivate());

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token));

        assertEquals("Invalid JWT signature", exception.getMessage());
        verifyNoInteractions(tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(ints = {63, 65})
    void testWhenSignatureLengthInvalid_thenRejectToken(int length) throws Exception {
        trustSigningKey();
        var parts = signToken(header, claims, signingKeyPair.getPrivate()).split("\\.");
        parts[2] = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[length]);

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(String.join(".", parts)));

        assertEquals("ES256 signature must be 64 bytes", exception.getMessage());
        verifyNoInteractions(tenantIssuerClientMock);
    }

    @Test
    void testWhenSigningKeyUnknown_thenRejectWithoutIssuerLookup() throws Exception {
        var failure = new InvalidAccessTokenException("Unknown signing key");
        when(jwksKeyProviderMock.getKey(TEST_KID)).thenThrow(failure);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertSame(failure, assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token)));
        verifyNoInteractions(tenantIssuerClientMock);
    }

    @Test
    void testWhenAudienceArrayIncludesApi_thenReturnAllAudiences() throws Exception {
        trustSigningKeyAndIssuer();
        claims.putArray("aud").add("another-api").add(TEST_AUDIENCE);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertEquals(Set.of("another-api", TEST_AUDIENCE), accessTokenVerifier.verify(token).audiences());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"another-api\"", "\"janus-api/other\"", "\"JANUS-API\"", "[\"another-api\"]"})
    void testWhenAudienceDoesNotMatchApi_thenRejectToken(String json) throws Exception {
        trustSigningKey();
        claims.set("aud", OBJECT_MAPPER.readTree(json));
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token));

        assertEquals("Token audience does not include this API", exception.getMessage());
        verifyNoInteractions(tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"\"", "\" \"", "[]", "42", "{}",
            "[\"janus-api\", 42]", "[\"janus-api\", \"\"]", "[\"janus-api\", null]"})
    void testWhenAudienceMalformed_thenRejectToken(String json) throws Exception {
        claims.set("aud", OBJECT_MAPPER.readTree(json));
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "not-a-uuid"})
    void testWhenTenantIdInvalid_thenRejectToken(String tenantId) throws Exception {
        trustSigningKey();
        claims.put("tenant_id", tenantId);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(tenantIssuerClientMock);
    }

    @Test
    void testWhenTenantIdMissing_thenRejectToken() throws Exception {
        trustSigningKey();
        claims.remove("tenant_id");
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(tenantIssuerClientMock);
    }

    @Test
    void testWhenIssuerDoesNotBelongToTokenTenant_thenRejectToken() throws Exception {
        trustSigningKey();
        claims.put("tenant_id", OTHER_TENANT_ID.toString());
        when(tenantIssuerClientMock.getIssuer(OTHER_TENANT_ID)).thenReturn("https://other-tenant.example.com");
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token));

        assertEquals("Token issuer does not match its tenant", exception.getMessage());
        verify(tenantIssuerClientMock).getIssuer(OTHER_TENANT_ID);
    }

    @Test
    void testWhenIssuerLookupFails_thenDoNotVerifyToken() throws Exception {
        trustSigningKey();
        var failure = new InvalidServiceResponseException("Issuer service unavailable");
        when(tenantIssuerClientMock.getIssuer(TEST_TENANT_ID)).thenThrow(failure);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertSame(failure, assertThrows(InvalidServiceResponseException.class,
                () -> accessTokenVerifier.verify(token)));
    }

    @ParameterizedTest
    @MethodSource("invalidTimestampClaims")
    void testWhenTimestampNotSupportedInteger_thenRejectToken(String name, String json) throws Exception {
        claims.set(name, OBJECT_MAPPER.readTree(json));
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @CsvSource({"exp, -29", "iat, 30", "nbf, 30"})
    void testWhenTimestampWithinClockSkew_thenAcceptToken(String name, long offset) throws Exception {
        trustSigningKeyAndIssuer();
        claims.put(name, TEST_NOW.getEpochSecond() + offset);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertEquals(TEST_SUBJECT, accessTokenVerifier.verify(token).subject());
    }

    @ParameterizedTest
    @CsvSource({
            "exp, -30, Access token has expired",
            "iat, 31, iat must not be in the future beyond the allowed clock skew",
            "nbf, 31, Access token is not yet valid"
    })
    void testWhenTimestampOutsideClockSkew_thenRejectToken(String name, long offset, String message) throws Exception {
        claims.put(name, TEST_NOW.getEpochSecond() + offset);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token));

        assertEquals(message, exception.getMessage());
        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @CsvSource({"exp, 0", "iat, 1", "nbf, 1"})
    void testWhenClockSkewZero_thenRejectExpiredOrFutureToken(String name, long offset) throws Exception {
        accessTokenVerifier = new AccessTokenVerifier(OBJECT_MAPPER, 0,
                jwksKeyProviderMock, TEST_AUDIENCE, tenantIssuerClientMock);
        claims.put(name, TEST_NOW.getEpochSecond() + offset);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertThrows(InvalidAccessTokenException.class, () -> accessTokenVerifier.verify(token));

        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0})
    void testWhenExpiryNotAfterIssuance_thenRejectToken(long offset) throws Exception {
        claims.put("iat", TEST_NOW.getEpochSecond());
        claims.put("exp", TEST_NOW.getEpochSecond() + offset);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token));

        assertEquals("exp must be after iat", exception.getMessage());
        verifyNoInteractions(jwksKeyProviderMock, tenantIssuerClientMock);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void testWhenScopeMissingOrEmpty_thenReturnNoScopes(String scope) throws Exception {
        trustSigningKeyAndIssuer();
        claims.remove("scope");
        if (scope != null) {
            claims.put("scope", scope);
        }
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertEquals(Set.of(), accessTokenVerifier.verify(token).scopes());
    }

    @Test
    void testWhenScopesRepeated_thenReturnDistinctScopes() throws Exception {
        trustSigningKeyAndIssuer();
        claims.put("scope", "users:read users:write users:read");
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertEquals(Set.of("users:read", "users:write"), accessTokenVerifier.verify(token).scopes());
    }

    @Test
    void testWhenScopeContainsAllowedPunctuation_thenPreserveScopeName() throws Exception {
        trustSigningKeyAndIssuer();
        String scope = "!#[]~+/:%";
        claims.put("scope", scope);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        assertEquals(Set.of(scope), accessTokenVerifier.verify(token).scopes());
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", " users:read", "users:read ", "users:read  users:write",
            "users:\tread", "users:\nread", "users:\"read", "users:\\read", "usérs:read", "users:\u007fread"})
    void testWhenScopeNamesMalformed_thenRejectToken(String scope) throws Exception {
        trustSigningKeyAndIssuer();
        claims.put("scope", scope);
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token));

        assertEquals("scope must contain valid space-separated scope names", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "42", "[]"})
    void testWhenScopeNotString_thenRejectToken(String json) throws Exception {
        trustSigningKeyAndIssuer();
        claims.set("scope", OBJECT_MAPPER.readTree(json));
        var token = signToken(header, claims, signingKeyPair.getPrivate());

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> accessTokenVerifier.verify(token));

        assertEquals("scope must be a space-separated string", exception.getMessage());
    }

    private void trustSigningKey() {
        when(jwksKeyProviderMock.getKey(TEST_KID)).thenReturn((ECPublicKey) signingKeyPair.getPublic());
    }

    private void trustSigningKeyAndIssuer() {
        trustSigningKey();
        when(tenantIssuerClientMock.getIssuer(TEST_TENANT_ID)).thenReturn(TEST_ISSUER);
    }

    private static Stream<Arguments> invalidHeaderClaims() {
        var invalidTypes = Stream.of("typ", "alg", "kid")
                .flatMap(name -> Stream.of("null", "\"\"", "\" \"", "42")
                        .map(json -> Arguments.of(name, json)));
        return Stream.concat(invalidTypes, Stream.of(
                Arguments.of("typ", "\"JWT\""),
                Arguments.of("alg", "\"none\""),
                Arguments.of("alg", "\"HS256\""),
                Arguments.of("alg", "\"es256\"")));
    }

    private static Stream<Arguments> invalidRequiredTextClaims() {
        return Stream.of("iss", "sub", "client_id", "jti")
                .flatMap(name -> Stream.of("null", "\"\"", "\" \"", "42")
                        .map(json -> Arguments.of(name, json)));
    }

    private static Stream<Arguments> invalidTimestampClaims() {
        return Stream.of("iat", "exp", "nbf")
                .flatMap(name -> Stream.of("null", "1.5", "\"1800000000\"", "9223372036854775808")
                        .map(json -> Arguments.of(name, json)));
    }
}
