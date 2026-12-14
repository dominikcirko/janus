package janus.auth.oauth2.authorization.adapter.out.http;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.UserAuthority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class UserAuthorityClientIntegrationTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final String TEST_BASE_URL = "http://tenancy.example.com";
    private static final String AUTHORITY_ENDPOINT_TEMPLATE = TEST_BASE_URL + "/internal/tenants/%s/members/%s/authority";
    private static final String AUTHORITY_RESPONSE_TEMPLATE =
            "{\"tenantRole\":%s,\"organizationAdministrator\":%s,\"organizationCreator\":%s}";
    private static final String ROLE_NAME_TEMPLATE = "\"%s\"";
    private static final String NULL_ROLE_VALUE = "null";
    private static final String MEMBER_RESPONSE = authorityResponse(TenantRole.MEMBER, false, false);
    private static final String OWNER_RESPONSE = authorityResponse(TenantRole.OWNER, true, true);
    private static final String NO_AUTHORITY_RESPONSE = authorityResponse(null, false, false);
    private static final String MISSING_AUTHORITY_MESSAGE = "Tenancy service did not return user authority";
    private static final String LOOKUP_FAILURE_MESSAGE = "Tenancy service could not resolve user authority";

    private MockRestServiceServer server;
    private UserAuthorityClient userAuthorityClient;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder().baseUrl(TEST_BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        userAuthorityClient = new UserAuthorityClient(builder.build());
    }

    @AfterEach
    void tearDown() {
        server.verify();
    }

    @ParameterizedTest
    @EnumSource(TenantRole.class)
    void testWhenTenantRoleReturned_thenReadAuthority(TenantRole role) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(authorityResponse(role, false, false), MediaType.APPLICATION_JSON));

        var expected = new UserAuthority(Optional.of(role), false, false);

        assertEquals(Optional.of(expected), userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void testWhenOrganizationPermissionsReturned_thenKeepFlagsIndependent(
            boolean organizationAdministrator, boolean organizationCreator) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(authorityResponse(TenantRole.MEMBER,
                        organizationAdministrator, organizationCreator), MediaType.APPLICATION_JSON));

        var expected = new UserAuthority(Optional.of(TenantRole.MEMBER),
                organizationAdministrator, organizationCreator);

        assertEquals(Optional.of(expected), userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"organizationAdministrator\":true,\"organizationCreator\":true}",
            "{\"tenantRole\":null,\"organizationAdministrator\":true,\"organizationCreator\":true}"
    })
    void testWhenTenantRoleAbsent_thenKeepOrganizationPermissions(String response) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var expected = new UserAuthority(Optional.empty(), true, true);

        assertEquals(Optional.of(expected), userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
    }

    @Test
    void testWhenUserHasNoPermissions_thenReturnAuthorityWithoutGrants() {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(NO_AUTHORITY_RESPONSE, MediaType.APPLICATION_JSON));

        var expected = new UserAuthority(Optional.empty(), false, false);

        assertEquals(Optional.of(expected), userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
    }

    @Test
    void testWhenDifferentUsersAndTenantsRequested_thenUseSuppliedIdentifiers() {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(OWNER_RESPONSE, MediaType.APPLICATION_JSON));
        expectAuthorityRequest(OTHER_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(MEMBER_RESPONSE, MediaType.APPLICATION_JSON));
        expectAuthorityRequest(TEST_TENANT_ID, OTHER_USER_ID)
                .andRespond(withSuccess(NO_AUTHORITY_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.of(new UserAuthority(Optional.of(TenantRole.OWNER), true, true)),
                userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(new UserAuthority(Optional.of(TenantRole.MEMBER), false, false)),
                userAuthorityClient.find(OTHER_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(new UserAuthority(Optional.empty(), false, false)),
                userAuthorityClient.find(TEST_TENANT_ID, OTHER_USER_ID));
    }

    @Test
    void testWhenPermissionsRemoved_thenReadCurrentAuthorityOnNextCall() {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(OWNER_RESPONSE, MediaType.APPLICATION_JSON));
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(NO_AUTHORITY_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.of(new UserAuthority(Optional.of(TenantRole.OWNER), true, true)),
                userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(new UserAuthority(Optional.empty(), false, false)),
                userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
    }

    @Test
    void testWhenTenantNotFound_thenReturnEmptyAndFetchAgainOnNextCall() {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body(OWNER_RESPONSE)
                        .contentType(MediaType.APPLICATION_JSON));
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(MEMBER_RESPONSE, MediaType.APPLICATION_JSON));

        assertEquals(Optional.empty(), userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
        assertEquals(Optional.of(new UserAuthority(Optional.of(TenantRole.MEMBER), false, false)),
                userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"CREATED", "ACCEPTED", "FOUND"})
    void testWhenStatusNotOk_thenRejectServiceResponse(HttpStatus status) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(status).body(OWNER_RESPONSE).contentType(MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(MISSING_AUTHORITY_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"OK", "NO_CONTENT"})
    void testWhenResponseEmpty_thenRejectServiceResponse(HttpStatus status) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(MISSING_AUTHORITY_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            NULL_ROLE_VALUE, "{}",
            "{\"organizationAdministrator\":true}",
            "{\"organizationCreator\":true}",
            "{\"organizationAdministrator\":null,\"organizationCreator\":true}",
            "{\"organizationAdministrator\":true,\"organizationCreator\":null}"
    })
    void testWhenRequiredFlagMissingOrNull_thenRejectServiceResponse(String response) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(MISSING_AUTHORITY_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUPER_ADMIN", "admin", "", " "})
    void testWhenTenantRoleNameInvalid_thenRejectServiceResponse(String role) {
        var response = AUTHORITY_RESPONSE_TEMPLATE.formatted(ROLE_NAME_TEMPLATE.formatted(role), false, false);
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testWhenTenantRoleIsNumericOrQuotedOrdinal_thenRejectServiceResponse(boolean quoted) {
        var ordinal = TenantRole.OWNER.ordinal();
        var roleJson = quoted ? ROLE_NAME_TEMPLATE.formatted(ordinal) : Integer.toString(ordinal);
        var response = AUTHORITY_RESPONSE_TEMPLATE.formatted(roleJson, false, false);
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[]", "true", "\"OWNER\"", "{",
            "{\"tenantRole\":{},\"organizationAdministrator\":false,\"organizationCreator\":false}",
            "{\"tenantRole\":true,\"organizationAdministrator\":false,\"organizationCreator\":false}",
            "{\"organizationAdministrator\":{},\"organizationCreator\":false}",
            "{\"organizationAdministrator\":\"invalid\",\"organizationCreator\":false}",
            "{\"organizationAdministrator\":false,\"organizationCreator\":[]}",
            "{\"organizationAdministrator\":false,\"organizationCreator\":\"invalid\"}"
    })
    void testWhenResponseMalformedOrWrongType_thenRejectServiceResponse(String response) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {
            "BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "TOO_MANY_REQUESTS", "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE"
    })
    void testWhenOtherHttpErrorReturned_thenRejectLookup(HttpStatus status) {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withStatus(status).body(OWNER_RESPONSE).contentType(MediaType.APPLICATION_JSON));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @Test
    void testWhenRequestTimesOut_thenRejectLookup() {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withException(new SocketTimeoutException("Request timed out")));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    @Test
    void testWhenContentTypeUnsupported_thenRejectServiceResponse() {
        expectAuthorityRequest(TEST_TENANT_ID, TEST_USER_ID)
                .andRespond(withSuccess(OWNER_RESPONSE, MediaType.TEXT_PLAIN));

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userAuthorityClient.find(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(LOOKUP_FAILURE_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
    }

    private ResponseActions expectAuthorityRequest(UUID tenantId, UUID userId) {
        return server.expect(requestTo(AUTHORITY_ENDPOINT_TEMPLATE.formatted(tenantId, userId)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE));
    }

    private static String authorityResponse(TenantRole role, boolean organizationAdministrator,
                                            boolean organizationCreator) {
        var roleJson = role == null ? NULL_ROLE_VALUE : ROLE_NAME_TEMPLATE.formatted(role.name());
        return AUTHORITY_RESPONSE_TEMPLATE.formatted(roleJson, organizationAdministrator, organizationCreator);
    }
}
