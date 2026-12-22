package janus.common;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.SocketTimeoutException;
import java.security.interfaces.ECPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_KID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_NOW;
import static janus.common.testdata.JwksTestDataFactory.JWKS_URI;
import static janus.common.testdata.JwksTestDataFactory.OTHER_KID;
import static janus.common.testdata.JwksTestDataFactory.createJwk;
import static janus.common.testdata.JwksTestDataFactory.createJwks;
import static janus.common.testdata.JwksTestDataFactory.createSigningKeyPair;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class JwksKeyProviderCacheTest {

    private static final Duration CACHE_LIFETIME = Duration.ofMinutes(5);
    private static final Duration REFRESH_INTERVAL = Duration.ofSeconds(30);
    private static final Duration ONE_SECOND = Duration.ofSeconds(1);
    private static final long ONE_NANOSECOND = 1;
    private static final String UNKNOWN_KEY_MESSAGE = "Unknown signing key";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static ECPublicKey publicKey;
    private static ECPublicKey otherPublicKey;

    private MockedStatic<Instant> instantMock;
    private MockRestServiceServer server;
    private JwksKeyProvider provider;
    private AtomicReference<Instant> now;
    private ObjectNode jwk;
    private ObjectNode otherJwk;

    @BeforeAll
    static void setUpKeys() throws Exception {
        publicKey = (ECPublicKey) createSigningKeyPair().getPublic();
        otherPublicKey = (ECPublicKey) createSigningKeyPair().getPublic();
    }

    @BeforeEach
    void setUp() {
        jwk = createJwk(TEST_KID, publicKey);
        otherJwk = createJwk(OTHER_KID, otherPublicKey);
        now = new AtomicReference<>(TEST_NOW);
        instantMock = mockStatic(Instant.class, CALLS_REAL_METHODS);
        instantMock.when(Instant::now).thenAnswer(_ -> now.get());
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

    @Test
    void testWhenCachedKeyRequested_thenAvoidHttpUntilExactExpiry() {
        expectKeys(jwk);
        expectKeys(createJwk(TEST_KID, otherPublicKey));
        assertEquals(publicKey, provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(CACHE_LIFETIME).minusNanos(ONE_NANOSECOND));
        assertEquals(publicKey, provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(CACHE_LIFETIME));
        assertEquals(otherPublicKey, provider.getKey(TEST_KID));
        assertEquals(otherPublicKey, provider.getKey(TEST_KID));
    }

    @Test
    void testWhenUnknownKidRequested_thenRefreshOnlyAtIntervalBoundary() {
        expectKeys(jwk);
        expectKeys(jwk, otherJwk);
        assertEquals(publicKey, provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(REFRESH_INTERVAL).minusNanos(ONE_NANOSECOND));
        var exception = assertThrows(InvalidAccessTokenException.class, () -> provider.getKey(OTHER_KID));
        assertEquals(UNKNOWN_KEY_MESSAGE, exception.getMessage());

        now.set(TEST_NOW.plus(REFRESH_INTERVAL));
        assertEquals(otherPublicKey, provider.getKey(OTHER_KID));
        assertEquals(publicKey, provider.getKey(TEST_KID));
    }

    @Test
    void testWhenRefreshRemovesKey_thenDoNotKeepItFromPreviousSet() {
        expectKeys(jwk);
        expectKeys(otherJwk);
        assertEquals(publicKey, provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(REFRESH_INTERVAL));
        assertEquals(otherPublicKey, provider.getKey(OTHER_KID));

        var exception = assertThrows(InvalidAccessTokenException.class, () -> provider.getKey(TEST_KID));
        assertEquals(UNKNOWN_KEY_MESSAGE, exception.getMessage());
    }

    @Test
    void testWhenInitialFetchTimesOut_thenReuseFailureUntilRetryAndRecover() {
        var timeout = new SocketTimeoutException("JWKS request timed out");
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET)).andRespond(withException(timeout));
        expectKeys(jwk);

        var failure = assertThrows(ResourceAccessException.class, () -> provider.getKey(TEST_KID));
        assertSame(timeout, failure.getCause());

        now.set(TEST_NOW.plus(REFRESH_INTERVAL).minusNanos(ONE_NANOSECOND));
        assertSame(failure, assertThrows(ResourceAccessException.class, () -> provider.getKey(OTHER_KID)));

        now.set(TEST_NOW.plus(REFRESH_INTERVAL));
        assertEquals(publicKey, provider.getKey(TEST_KID));
    }

    @Test
    void testWhenRefreshFails_thenKeepUnexpiredKeysAndClearFailureAfterRecovery() {
        expectKeys(jwk);
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        expectKeys(otherJwk);
        assertEquals(publicKey, provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(REFRESH_INTERVAL));
        var failure = assertThrows(HttpServerErrorException.ServiceUnavailable.class,
                () -> provider.getKey(OTHER_KID));

        now.set(TEST_NOW.plus(REFRESH_INTERVAL).plus(ONE_SECOND));
        assertEquals(publicKey, provider.getKey(TEST_KID));
        assertSame(failure, assertThrows(HttpServerErrorException.ServiceUnavailable.class,
                () -> provider.getKey(OTHER_KID)));

        now.set(TEST_NOW.plus(REFRESH_INTERVAL).plus(REFRESH_INTERVAL));
        assertEquals(otherPublicKey, provider.getKey(OTHER_KID));
        var exception = assertThrows(InvalidAccessTokenException.class, () -> provider.getKey(TEST_KID));
        assertEquals(UNKNOWN_KEY_MESSAGE, exception.getMessage());
    }

    @Test
    void testWhenMalformedRefreshContainsValidEntries_thenDoNotReplacePreviousCache() {
        expectKeys(jwk);
        expectKeys(otherJwk, createJwk(OTHER_KID, publicKey));
        assertEquals(publicKey, provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(REFRESH_INTERVAL));
        var failure = assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(OTHER_KID));
        assertEquals("Duplicate signing-key kid", failure.getMessage());
        assertEquals(publicKey, provider.getKey(TEST_KID));
        assertSame(failure, assertThrows(InvalidServiceResponseException.class, () -> provider.getKey(OTHER_KID)));
    }

    @Test
    void testWhenExpiredCacheCannotRefresh_thenRejectOldKeyUntilRecovery() {
        expectKeys(jwk);
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        expectKeys(createJwk(TEST_KID, otherPublicKey));
        assertEquals(publicKey, provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(CACHE_LIFETIME));
        var failure = assertThrows(HttpServerErrorException.ServiceUnavailable.class,
                () -> provider.getKey(TEST_KID));

        now.set(TEST_NOW.plus(CACHE_LIFETIME).plus(REFRESH_INTERVAL).minusNanos(ONE_NANOSECOND));
        assertSame(failure, assertThrows(HttpServerErrorException.ServiceUnavailable.class,
                () -> provider.getKey(TEST_KID)));

        now.set(TEST_NOW.plus(CACHE_LIFETIME).plus(REFRESH_INTERVAL));
        assertEquals(otherPublicKey, provider.getKey(TEST_KID));
    }

    private void expectKeys(ObjectNode... keys) {
        server.expect(requestTo(JWKS_URI)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(OBJECT_MAPPER.writeValueAsString(createJwks(keys)), MediaType.APPLICATION_JSON));
    }
}
