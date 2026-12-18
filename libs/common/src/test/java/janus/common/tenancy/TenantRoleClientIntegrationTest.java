package janus.common.tenancy;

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
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.util.Optional;
import java.util.UUID;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_USER_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class TenantRoleClientIntegrationTest {

    private static final String TEST_BASE_URL = "http://tenancy.example.com";
    private static final String ROLE_ENDPOINT_TEMPLATE = TEST_BASE_URL + "/internal/tenants/%s/members/%s/role";
    private static final String ROLE_RESPONSE_TEMPLATE = "{\"role\":\"%s\"}";
    private static final String NUMERIC_ROLE_RESPONSE_TEMPLATE = "{\"role\":%s}";
    private static final String OWNER_RESPONSE = ROLE_RESPONSE_TEMPLATE.formatted(TenantRole.OWNER.name());
    private static final String ADMIN_RESPONSE = ROLE_RESPONSE_TEMPLATE.formatted(TenantRole.ADMIN.name());
    private static final String MEMBER_RESPONSE = ROLE_RESPONSE_TEMPLATE.formatted(TenantRole.MEMBER.name());
    private static final String MISSING_ROLE_MESSAGE = "Tenancy service did not return an active tenant role";
    private static final String LOOKUP_FAILURE_MESSAGE = "Tenancy service could not resolve the tenant role";

    private MockRestServiceServer server;
    private TenantRoleClient tenantRoleClient;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder().baseUrl(TEST_BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        tenantRoleClient = new TenantRoleClient(builder.build());
    }

    @AfterEach
    void tearDown() {
        server.verify();
    }

    @ParameterizedTest
    @EnumSource(TenantRole.class)
    void testWhenActiveRoleReturned_thenReadRole(TenantRole role) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(ROLE_RESPONSE_TEMPLATE.formatted(role.name()), MediaType.APPLICATION_JSON));

        assertEquals(Optional.of(role), tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));
    }

    @Test
    void testWhenDifferentMembershipsRequested_thenUseSuppliedTenantAndUser() {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(OWNER_RESPONSE, MediaType.APPLICATION_JSON));
        expectRoleRequest(OTHER_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(MEMBER_RESPONSE, MediaType.APPLICATION_JSON));
        expectRoleRequest(TEST_TENANT_ID, OTHER_USER_ID)
                .andRespond(withSuccess(ADMIN_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.of(TenantRole.OWNER), tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(TenantRole.MEMBER), tenantRoleClient.findActiveRole(OTHER_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(TenantRole.ADMIN), tenantRoleClient.findActiveRole(TEST_TENANT_ID, OTHER_USER_ID));
    }

    @Test
    void testWhenMembershipNotFound_thenReturnEmptyAndFetchAgainOnNextCall() {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body(OWNER_RESPONSE)
                        .contentType(MediaType.APPLICATION_JSON));
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(MEMBER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.empty(), tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(TenantRole.MEMBER), tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));
    }

    @Test
    void testWhenRoleChangedOrMembershipRemoved_thenUseCurrentAuthority() {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(ADMIN_RESPONSE, MediaType.APPLICATION_JSON));
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(MEMBER_RESPONSE, MediaType.APPLICATION_JSON));
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertEquals(Optional.of(TenantRole.ADMIN), tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(TenantRole.MEMBER), tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.empty(), tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"CREATED", "ACCEPTED", "NO_CONTENT", "FOUND"})
    void testWhenStatusNotOk_thenRejectServiceResponse(HttpStatus status) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(status).body(OWNER_RESPONSE).contentType(MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(MISSING_ROLE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @Test
    void testWhenResponseEmpty_thenRejectServiceResponse() {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(MISSING_ROLE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "{\"role\":null}"})
    void testWhenRoleMissing_thenRejectServiceResponse(String response) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(MISSING_ROLE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUPER_ADMIN", "admin", "owner", "", " "})
    void testWhenRoleNameInvalid_thenRejectServiceResponse(String role) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(ROLE_RESPONSE_TEMPLATE.formatted(role), MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @EnumSource(TenantRole.class)
    void testWhenRoleIsEnumOrdinal_thenRejectServiceResponse(TenantRole role) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(NUMERIC_ROLE_RESPONSE_TEMPLATE.formatted(role.ordinal()),
                        MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @EnumSource(TenantRole.class)
    void testWhenRoleIsQuotedEnumOrdinal_thenRejectServiceResponse(TenantRole role) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(ROLE_RESPONSE_TEMPLATE.formatted(role.ordinal()), MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "\"OWNER\"", "true", "{\"role\":true}", "{\"role\":{}}", "{\"role\":[]}"})
    void testWhenResponseWrongType_thenRejectServiceResponse(String response) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @Test
    void testWhenResponseJsonMalformed_thenRejectServiceResponse() {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess("{", MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {
            "BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "TOO_MANY_REQUESTS", "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE"
    })
    void testWhenOtherHttpErrorReturned_thenRejectLookup(HttpStatus status) {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(status).body(OWNER_RESPONSE).contentType(MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @Test
    void testWhenRequestTimesOut_thenRejectLookup() {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withException(new SocketTimeoutException("Request timed out")));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @Test
    void testWhenContentTypeUnsupported_thenRejectServiceResponse() {
        expectRoleRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(OWNER_RESPONSE, MediaType.TEXT_PLAIN));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantRoleClient.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    private ResponseActions expectRoleRequest(UUID tenantId, UUID userId) {
        return server.expect(requestTo(ROLE_ENDPOINT_TEMPLATE.formatted(tenantId, userId)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE));
    }
}
