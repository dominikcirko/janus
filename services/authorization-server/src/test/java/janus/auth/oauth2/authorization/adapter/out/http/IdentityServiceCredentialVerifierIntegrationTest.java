package janus.auth.oauth2.authorization.adapter.out.http;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;

import java.net.SocketTimeoutException;
import java.util.Optional;
import java.util.UUID;

import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.OTHER_TENANT_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.OTHER_USER_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_AUTHORIZATION;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_BASE_URL;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_EMAIL;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_PASSWORD;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_TENANT_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_USER_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.createConfiguredIdentityServiceClient;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class IdentityServiceCredentialVerifierIntegrationTest {

    private static final String AUTHENTICATION_ENDPOINT = TEST_BASE_URL + "/internal/identity/authenticate";
    private static final String REQUEST_TEMPLATE = """
            {"tenantId":"%s","email":"%s","password":"%s"}
            """;
    private static final String USER_RESPONSE_TEMPLATE = "{\"userId\":\"%s\"}";
    private static final String VERIFIED_USER_RESPONSE = USER_RESPONSE_TEMPLATE.formatted(TEST_USER_ID);
    private static final String OTHER_USER_RESPONSE = USER_RESPONSE_TEMPLATE.formatted(OTHER_USER_ID);
    private static final String MISSING_USER_MESSAGE = "Identity service did not return a verified user ID";
    private static final String VERIFICATION_FAILURE_MESSAGE = "Identity service could not verify credentials";
    private static final String SERVICE_ERROR_CODE = "INVALID_SERVICE_RESPONSE";
    private static final String UPSTREAM_DETAILS =
            "upstream credential detail: " + TEST_PASSWORD + " " + TEST_AUTHORIZATION;
    private static final String ESCAPED_PASSWORD = "quoted\"password\\with\nnewline";
    private static final String ESCAPED_REQUEST_TEMPLATE = """
            {"tenantId":"%s","email":"%s","password":"quoted\\\"password\\\\with\\nnewline"}
            """;

    private MockRestServiceServer server;
    private IdentityServiceCredentialVerifier credentialVerifier;

    @BeforeEach
    void setUp() {
        // Keep the production base URL and service authentication while replacing network I/O.
        var builder = createConfiguredIdentityServiceClient().mutate();
        server = MockRestServiceServer.bindTo(builder).build();
        credentialVerifier = new IdentityServiceCredentialVerifier(builder.build());
    }

    @AfterEach
    void tearDown() {
        server.verify();
    }

    @Test
    void testWhenCredentialsVerified_thenPostJsonAndReadVerifiedUserId() {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withSuccess(VERIFIED_USER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.of(TEST_USER_ID), credentialVerifier.verify(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD));
    }

    @Test
    void testWhenTenantChanges_thenSendSuppliedTenantAndReadCurrentIdentity() {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withSuccess(VERIFIED_USER_RESPONSE, MediaType.APPLICATION_JSON));
        expectCredentialRequest(OTHER_TENANT_ID)
                .andRespond(withSuccess(OTHER_USER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.of(TEST_USER_ID), credentialVerifier.verify(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD));
        assertEquals(Optional.of(OTHER_USER_ID), credentialVerifier.verify(OTHER_TENANT_ID, TEST_EMAIL, TEST_PASSWORD));
    }

    @Test
    void testWhenPasswordContainsJsonCharacters_thenPreservePasswordInJsonBody() {
        expectCredentialRequest(ESCAPED_REQUEST_TEMPLATE.formatted(TEST_TENANT_ID, TEST_EMAIL))
                .andRespond(withSuccess(VERIFIED_USER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.of(TEST_USER_ID),
                credentialVerifier.verify(TEST_TENANT_ID, TEST_EMAIL, ESCAPED_PASSWORD));
    }

    @Test
    void testWhenCredentialsRejected_thenReturnEmptyAndAllowSubsequentVerification() {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withSuccess(VERIFIED_USER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.empty(), credentialVerifier.verify(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD));
        assertEquals(Optional.of(TEST_USER_ID), credentialVerifier.verify(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"CREATED", "ACCEPTED", "FOUND"})
    void testWhenResponseStatusNotOk_thenRejectVerifiedUser(HttpStatus status) {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withStatus(status).body(VERIFIED_USER_RESPONSE).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(MISSING_USER_MESSAGE);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"OK", "NO_CONTENT"})
    void testWhenResponseEmpty_thenRejectVerifiedUser(HttpStatus status) {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(MISSING_USER_MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"userId\":null}", "null"})
    void testWhenUserIdMissingOrNull_thenRejectVerifiedUser(String response) {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        assertInvalidResponse(MISSING_USER_MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "{\"userId\":\"not-a-uuid\"}", "{\"userId\":{}}"})
    void testWhenResponseMalformedOrUserIdWrongType_thenReportSafeServiceFailure(String response) {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        assertInvalidResponse(VERIFICATION_FAILURE_MESSAGE);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {
            "BAD_REQUEST", "UNAUTHORIZED", "NOT_FOUND", "CONFLICT", "TOO_MANY_REQUESTS",
            "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE"
    })
    void testWhenOtherHttpErrorReturned_thenReportSafeServiceFailure(HttpStatus status) {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withStatus(status).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));

        assertInvalidResponse(VERIFICATION_FAILURE_MESSAGE);
    }

    @Test
    void testWhenRequestTimesOut_thenReportSafeServiceFailure() {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withException(new SocketTimeoutException(UPSTREAM_DETAILS)));

        assertInvalidResponse(VERIFICATION_FAILURE_MESSAGE);
    }

    @Test
    void testWhenResponseContentTypeUnsupported_thenReportSafeServiceFailure() {
        expectCredentialRequest(TEST_TENANT_ID)
                .andRespond(withSuccess(VERIFIED_USER_RESPONSE, MediaType.TEXT_PLAIN));

        assertInvalidResponse(VERIFICATION_FAILURE_MESSAGE);
    }

    private ResponseActions expectCredentialRequest(UUID tenantId) {
        return expectCredentialRequest(REQUEST_TEMPLATE.formatted(tenantId, TEST_EMAIL, TEST_PASSWORD));
    }

    private ResponseActions expectCredentialRequest(String requestJson) {
        return server.expect(requestTo(AUTHENTICATION_ENDPOINT))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json(requestJson));
    }

    private void assertInvalidResponse(String expectedMessage) {
        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> credentialVerifier.verify(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD));

        assertEquals(expectedMessage, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
        assertEquals(SERVICE_ERROR_CODE, exception.getErrorCode());
        assertNull(exception.getCause());
    }
}
