package janus.common.security.token;

import janus.common.cache.TenantIssuerCache;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.SocketTimeoutException;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class TenantIssuerClientIntegrationTest {

    private static final String INVALID_RESPONSE_MESSAGE = "Tenant issuer response must be a JSON object";

    private static final String TEST_BASE_URL = "http://tenancy.example.com";
    private static final String ISSUER_ENDPOINT_TEMPLATE = TEST_BASE_URL + "/internal/tenants/%s/issuer";
    private static final String ISSUER_RESPONSE_TEMPLATE = "{\"issuer\":\"%s\"}";
    private static final String TEST_ISSUER_ENDPOINT =
            ISSUER_ENDPOINT_TEMPLATE.formatted(TEST_TENANT_ID);
    private static final String OTHER_ISSUER_ENDPOINT =
            ISSUER_ENDPOINT_TEMPLATE.formatted(OTHER_TENANT_ID);
    private static final String OTHER_ISSUER = "https://other-tenant.example.com";
    private static final String VALID_ISSUER_RESPONSE = ISSUER_RESPONSE_TEMPLATE.formatted(TEST_ISSUER);
    private static final String OTHER_ISSUER_RESPONSE = ISSUER_RESPONSE_TEMPLATE.formatted(OTHER_ISSUER);

    private MockRestServiceServer server;
    private ConcurrentMapCache cache;
    private TenantIssuerClient tenantIssuerClient;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder().baseUrl(TEST_BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        cache = new ConcurrentMapCache(TenantIssuerCache.NAME);
        tenantIssuerClient = new TenantIssuerClient(builder.build(), new TenantIssuerCache(cache));
    }

    @AfterEach
    void tearDown() {
        server.verify();
    }

    @Test
    void testWhenIssuerNotCached_thenFetchAndCacheIssuer() {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(VALID_ISSUER_RESPONSE, MediaType.APPLICATION_JSON));

        var result = tenantIssuerClient.getIssuer(TEST_TENANT_ID);

        assertEquals(TEST_ISSUER, result);
        assertEquals(TEST_ISSUER, cache.get(TEST_TENANT_ID.toString(), String.class));
        assertEquals(TEST_ISSUER, tenantIssuerClient.getIssuer(TEST_TENANT_ID));
    }

    @Test
    void testWhenIssuerCached_thenSkipHttpLookup() {
        cache.put(TEST_TENANT_ID.toString(), TEST_ISSUER);

        assertEquals(TEST_ISSUER, tenantIssuerClient.getIssuer(TEST_TENANT_ID));
    }

    @Test
    void testWhenDifferentTenantsRequested_thenKeepIssuersSeparate() {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(VALID_ISSUER_RESPONSE, MediaType.APPLICATION_JSON));
        server.expect(requestTo(OTHER_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(OTHER_ISSUER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(TEST_ISSUER, tenantIssuerClient.getIssuer(TEST_TENANT_ID));
        assertEquals(OTHER_ISSUER, tenantIssuerClient.getIssuer(OTHER_TENANT_ID));
        assertEquals(TEST_ISSUER, tenantIssuerClient.getIssuer(TEST_TENANT_ID));
        assertEquals(OTHER_ISSUER, tenantIssuerClient.getIssuer(OTHER_TENANT_ID));
    }

    @Test
    void testWhenTenantNotFound_thenRejectTokenAndAllowLaterLookup() {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .body(VALID_ISSUER_RESPONSE).contentType(MediaType.APPLICATION_JSON));
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(VALID_ISSUER_RESPONSE, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidAccessTokenException.class,
                () -> tenantIssuerClient.getIssuer(TEST_TENANT_ID));

        assertEquals("Unknown token tenant", exception.getMessage());
        assertEquals(HttpStatus.UNAUTHORIZED, exception.getHttpStatus());
        assertInstanceOf(HttpClientErrorException.NotFound.class, exception.getCause());
        assertNull(cache.get(TEST_TENANT_ID.toString()));
        assertEquals(TEST_ISSUER, tenantIssuerClient.getIssuer(TEST_TENANT_ID));
        assertEquals(TEST_ISSUER, tenantIssuerClient.getIssuer(TEST_TENANT_ID));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"OK", "NO_CONTENT"})
    void testWhenResponseEmpty_thenRejectServiceResponse(HttpStatus status) {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantIssuerClient.getIssuer(TEST_TENANT_ID));

        assertEquals(INVALID_RESPONSE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
        assertNull(cache.get(TEST_TENANT_ID.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "\"issuer\"", "42"})
    void testWhenResponseNotObject_thenRejectServiceResponse(String response) {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantIssuerClient.getIssuer(TEST_TENANT_ID));

        assertEquals(INVALID_RESPONSE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
        assertNull(cache.get(TEST_TENANT_ID.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"issuer\":null}", "{\"issuer\":\"\"}", "{\"issuer\":\" \"}",
            "{\"issuer\":42}", "{\"issuer\":[]}", "{\"issuer\":true}"})
    void testWhenIssuerMissingOrInvalid_thenRejectServiceResponse(String response) {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantIssuerClient.getIssuer(TEST_TENANT_ID));

        assertEquals("Tenant issuer response must contain a nonblank issuer", exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
        assertNull(cache.get(TEST_TENANT_ID.toString()));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {
            "BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "TOO_MANY_REQUESTS", "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE"
    })
    void testWhenOtherHttpErrorReturned_thenPropagateErrorWithoutCaching(HttpStatus status) {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(status));

        var exception = assertThrows(RestClientResponseException.class,
                () -> tenantIssuerClient.getIssuer(TEST_TENANT_ID));

        assertEquals(status, exception.getStatusCode());
        assertNull(cache.get(TEST_TENANT_ID.toString()));
    }

    @Test
    void testWhenResponseJsonMalformed_thenRejectWithoutCaching() {
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{", MediaType.APPLICATION_JSON));

        assertThrows(RestClientException.class, () -> tenantIssuerClient.getIssuer(TEST_TENANT_ID));

        assertNull(cache.get(TEST_TENANT_ID.toString()));
    }

    @Test
    void testWhenRequestTimesOut_thenPropagateFailureWithoutCaching() {
        var failure = new SocketTimeoutException("Request timed out");
        server.expect(requestTo(TEST_ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withException(failure));

        var exception = assertThrows(ResourceAccessException.class,
                () -> tenantIssuerClient.getIssuer(TEST_TENANT_ID));

        assertSame(failure, exception.getCause());
        assertNull(cache.get(TEST_TENANT_ID.toString()));
    }
}
