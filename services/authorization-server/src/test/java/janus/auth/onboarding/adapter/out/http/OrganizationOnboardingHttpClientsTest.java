package janus.auth.onboarding.adapter.out.http;

import janus.common.exceptionhandler.JanusBaseException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.SocketTimeoutException;
import java.util.List;

import static janus.auth.onboarding.testdata.OrganizationOnboardingTestData.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class OrganizationOnboardingHttpClientsTest {

    private static final String BEGIN_URL = BASE_URL + "/internal/organizations/onboarding";
    private static final String COMPLETE_URL = BEGIN_URL + "/" + REQUEST_ID + "/complete";
    private static final String OWNER_URL = BASE_URL + "/internal/identity/owners/register";
    private static final String BEGIN_JSON = """
            {"requestId":"%s","organizationName":"%s","organizationSlug":"%s",
             "tenantName":"%s","tenantSlug":"%s","environment":"%s","ownerEmail":"%s","issuerBaseUrl":"%s"}
            """.formatted(REQUEST_ID, ORGANIZATION_NAME, ORGANIZATION_SLUG, TENANT_NAME, TENANT_SLUG,
            ENVIRONMENT, EMAIL, ISSUER_BASE);
    private static final String OWNER_JSON = """
            {"requestId":"%s","tenantId":"%s","email":"%s","password":"%s","displayName":"%s"}
            """.formatted(REQUEST_ID, TENANT_ID, EMAIL, PASSWORD, DISPLAY_NAME);
    private static final String COMPLETION_JSON = "{\"ownerId\":\"%s\"}".formatted(OWNER_ID);
    private static final String OWNER_RESPONSE = "{\"userId\":\"%s\"}".formatted(OWNER_ID);
    private static final String UPSTREAM_DETAILS = PASSWORD + AUTHORIZATION;
    private static final String REQUEST_ID_FIELD = "id";
    private static final String EMPTY_JSON = "{}";
    private static final String NULL_JSON = "null";
    private static final String ARRAY_JSON = "[]";
    private static final String BROKEN_JSON = "{";
    private static final List<String> REQUIRED_FIELDS = List.of(REQUEST_ID_FIELD, "organizationId", "tenantId", "consoleClientId", "issuer");
    private static final List<String> INVALID_OWNER_RESPONSES =
            List.of(EMPTY_JSON, NULL_JSON, "{\"userId\":null}", "{\"userId\":\"invalid\"}", ARRAY_JSON, BROKEN_JSON);
    private static final List<String> MALFORMED_TENANCY_RESPONSES =
            List.of(EMPTY_JSON, NULL_JSON, ARRAY_JSON, BROKEN_JSON, "{\"id\":\"invalid\"}");
    private static final List<HttpStatus> UNEXPECTED_SUCCESS_STATUSES =
            List.of(HttpStatus.CREATED, HttpStatus.ACCEPTED, HttpStatus.NO_CONTENT, HttpStatus.FOUND);
    private static final List<HttpStatus> REGISTRATION_ERRORS = List.of(HttpStatus.BAD_REQUEST, HttpStatus.CONFLICT,
            HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND, HttpStatus.TOO_MANY_REQUESTS,
            HttpStatus.INTERNAL_SERVER_ERROR, HttpStatus.SERVICE_UNAVAILABLE);
    private static final List<HttpStatus> COMPLETION_ERRORS = List.of(HttpStatus.BAD_REQUEST, HttpStatus.CONFLICT,
            HttpStatus.FORBIDDEN, HttpStatus.SERVICE_UNAVAILABLE);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockRestServiceServer server;
    private TenancyServiceOnboardingClient tenancy;
    private IdentityServiceOrganizationOwnerRegistrar owners;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder().baseUrl(BASE_URL).defaultHeader(HttpHeaders.AUTHORIZATION, AUTHORIZATION);
        server = MockRestServiceServer.bindTo(builder).build();
        var client = builder.build();
        tenancy = new TenancyServiceOnboardingClient(client, properties());
        owners = new IdentityServiceOrganizationOwnerRegistrar(client);
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void testWhenOnboardingBegins_thenSendTrustedSettingsWithoutPasswordAndReadReservedIds() {
        expect(BEGIN_URL).andExpect(content().json(BEGIN_JSON, JsonCompareMode.STRICT))
                .andRespond(withSuccess(response(null), MediaType.APPLICATION_JSON));

        var result = tenancy.begin(input());

        assertEquals(REQUEST_ID, result.requestId());
        assertEquals(ORGANIZATION_ID, result.organizationId());
        assertEquals(TENANT_ID, result.tenantId());
        assertEquals(CLIENT_ID, result.dashboardClientId());
        assertEquals(ISSUER, result.issuer());
        assertNull(result.ownerId());
    }

    @Test
    void testWhenOwnerRegistered_thenSendSameRequestIdAndResolvedTenantWithCredentials() {
        expect(OWNER_URL).andExpect(content().json(OWNER_JSON, JsonCompareMode.STRICT))
                .andRespond(withSuccess(OWNER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(OWNER_ID, owners.register(TENANT_ID, input()));
    }

    @Test
    void testWhenOnboardingCompleted_thenSendOnlyOwnerIdAndReadCompletedResult() {
        expect(COMPLETE_URL).andExpect(content().json(COMPLETION_JSON, JsonCompareMode.STRICT))
                .andRespond(withSuccess(response(OWNER_ID), MediaType.APPLICATION_JSON));

        var result = tenancy.complete(REQUEST_ID, OWNER_ID);

        assertEquals(REQUEST_ID, result.requestId());
        assertEquals(OWNER_ID, result.ownerId());
    }

    @ParameterizedTest
    @FieldSource("REQUIRED_FIELDS")
    void testWhenBeginResponseLacksRequiredMetadata_thenRejectIt(String field) {
        var body = (ObjectNode) objectMapper.readTree(response(null));
        body.remove(field);
        expect(BEGIN_URL).andRespond(withSuccess(body.toString(), MediaType.APPLICATION_JSON));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.begin(request));
    }

    @ParameterizedTest
    @FieldSource("REQUIRED_FIELDS")
    void testWhenCompletionResponseLacksRequiredMetadata_thenRejectIt(String field) {
        var body = (ObjectNode) objectMapper.readTree(response(OWNER_ID));
        body.remove(field);
        expect(COMPLETE_URL).andRespond(withSuccess(body.toString(), MediaType.APPLICATION_JSON));

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.complete(REQUEST_ID, OWNER_ID));
    }

    @Test
    void testWhenResponseRefersToAnotherRequest_thenRejectIt() {
        var body = (ObjectNode) objectMapper.readTree(response(null));
        body.put(REQUEST_ID_FIELD, OWNER_ID.toString());
        expect(BEGIN_URL).andRespond(withSuccess(body.toString(), MediaType.APPLICATION_JSON));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.begin(request));
    }

    @ParameterizedTest
    @FieldSource("INVALID_OWNER_RESPONSES")
    void testWhenOwnerResponseMissingOrMalformed_thenRejectIt(String response) {
        expect(OWNER_URL).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> owners.register(TENANT_ID, request));
    }

    @ParameterizedTest
    @FieldSource("MALFORMED_TENANCY_RESPONSES")
    void testWhenTenancyResponseMalformed_thenRejectIt(String response) {
        expect(BEGIN_URL).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.begin(request));
    }

    @ParameterizedTest
    @FieldSource("UNEXPECTED_SUCCESS_STATUSES")
    void testWhenTenancySuccessStatusIsNotOk_thenRejectIt(HttpStatus status) {
        expect(BEGIN_URL).andRespond(withStatus(status).body(response(null)).contentType(MediaType.APPLICATION_JSON));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.begin(request));
    }

    @ParameterizedTest
    @FieldSource("UNEXPECTED_SUCCESS_STATUSES")
    void testWhenOwnerSuccessStatusIsNotOk_thenRejectIt(HttpStatus status) {
        expect(OWNER_URL).andRespond(withStatus(status).body(OWNER_RESPONSE).contentType(MediaType.APPLICATION_JSON));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> owners.register(TENANT_ID, request));
    }

    @ParameterizedTest
    @FieldSource("REGISTRATION_ERRORS")
    void testWhenBeginFails_thenTranslateStatusWithoutExposingUpstreamDetails(HttpStatus status) {
        expect(BEGIN_URL).andRespond(withStatus(status).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));
        var request = input();

        assertMappedFailure(status, () -> tenancy.begin(request));
    }

    @ParameterizedTest
    @FieldSource("REGISTRATION_ERRORS")
    void testWhenOwnerRegistrationFails_thenTranslateStatusWithoutExposingUpstreamDetails(HttpStatus status) {
        expect(OWNER_URL).andRespond(withStatus(status).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));
        var request = input();

        assertMappedFailure(status, () -> owners.register(TENANT_ID, request));
    }

    @ParameterizedTest
    @FieldSource("COMPLETION_ERRORS")
    void testWhenCompletionFails_thenReportServiceFailure(HttpStatus status) {
        expect(COMPLETE_URL).andRespond(withStatus(status).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.complete(REQUEST_ID, OWNER_ID));
    }

    @Test
    void testWhenBeginTimesOut_thenReturnSafeServiceFailure() {
        expect(BEGIN_URL).andRespond(withException(new SocketTimeoutException(UPSTREAM_DETAILS)));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.begin(request));
    }

    @Test
    void testWhenOwnerRegistrationTimesOut_thenReturnSafeServiceFailure() {
        expect(OWNER_URL).andRespond(withException(new SocketTimeoutException(UPSTREAM_DETAILS)));
        var request = input();

        assertSafeFailure(InvalidServiceResponseException.class, () -> owners.register(TENANT_ID, request));
    }

    @Test
    void testWhenCompletionTimesOut_thenReturnSafeServiceFailure() {
        expect(COMPLETE_URL).andRespond(withException(new SocketTimeoutException(UPSTREAM_DETAILS)));

        assertSafeFailure(InvalidServiceResponseException.class, () -> tenancy.complete(REQUEST_ID, OWNER_ID));
    }

    private ResponseActions expect(String uri) {
        return server.expect(requestTo(uri)).andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON));
    }

    private void assertMappedFailure(HttpStatus status, Executable operation) {
        if (status == HttpStatus.BAD_REQUEST) {
            assertSafeFailure(InvalidRequestException.class, operation);
        } else if (status == HttpStatus.CONFLICT) {
            assertSafeFailure(ResourceAlreadyExistsException.class, operation);
        } else {
            assertSafeFailure(InvalidServiceResponseException.class, operation);
        }
    }

    private void assertSafeFailure(Class<? extends JanusBaseException> expected, Executable operation) {
        var failure = assertThrows(JanusBaseException.class, operation);
        assertInstanceOf(expected, failure);
        assertFalse(failure.getMessage().contains(PASSWORD));
        assertFalse(failure.getMessage().contains(SERVICE_TOKEN));
        assertNull(failure.getCause());
    }
}
