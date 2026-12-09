package janus.tenancy.tenant.adapter.in.web;

import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.UserAuthority;
import janus.tenancy.tenant.adapter.in.web.security.InternalServiceAuthenticator;
import janus.tenancy.tenant.application.port.usecase.TenantMembershipUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.tenant.testdata.TenantTestDataFactory.TEST_TENANT_ID;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalTenantMembershipController.class)
@Import({InternalServiceAuthenticator.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "janus.security.tenant-issuer-service-token=tenant-service-test-token",
        "app.debug=false"
})
public class InternalTenantMembershipControllerTest {

    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String ROLE_ENDPOINT = InternalTenantMembershipController.PATH
            + "/{tenantId}/members/{userId}/role";
    private static final String AUTHORITY_ENDPOINT = InternalTenantMembershipController.PATH
            + "/{tenantId}/members/{userId}/authority";
    private static final String SERVICE_TOKEN = "tenant-service-test-token";
    private static final String BEARER_SCHEME = "Bearer";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String SPACE = " ";
    private static final String AUTHORIZATION = BEARER_PREFIX + SERVICE_TOKEN;
    private static final String ROLE_RESPONSE = "{\"role\":\"%s\"}";
    private static final String AUTHORITY_RESPONSE = """
            {"tenantRole":%s,"organizationAdministrator":%s,"organizationCreator":%s}
            """;
    private static final String STORAGE_FAILURE_MESSAGE = "Membership storage is unavailable";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String ERROR_STATUS_PATH = "$.error.statusCode";
    private static final String DEBUG_MESSAGE_PATH = "$.error.debugMessage";
    private static final String RESPONSE_PATH = "$.path";
    private static final String NOT_A_UUID = "not-a-uuid";
    private static final String TENANT_ID_PARAMETER = "tenantId";
    private static final String USER_ID_PARAMETER = "userId";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TenantMembershipUseCase tenantMembershipUseCaseMock;

    @ParameterizedTest
    @EnumSource(TenantRole.class)
    void testWhenActiveRoleExists_thenReturnTextualRole(TenantRole role) throws Exception {
        when(tenantMembershipUseCaseMock.findActiveRole(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(role));

        mockMvc.perform(get(ROLE_ENDPOINT, TEST_TENANT_ID, TEST_USER_ID)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(ROLE_RESPONSE.formatted(role.name()), JsonCompareMode.STRICT));

        verify(tenantMembershipUseCaseMock).findActiveRole(TEST_TENANT_ID, TEST_USER_ID);
    }

    @ParameterizedTest
    @MethodSource("requestIds")
    void testWhenRequestIdsChange_thenForwardBothIdsToEachLookup(UUID tenantId, UUID userId) throws Exception {
        when(tenantMembershipUseCaseMock.findActiveRole(tenantId, userId)).thenReturn(Optional.of(TenantRole.MEMBER));
        when(tenantMembershipUseCaseMock.getUserAuthority(tenantId, userId))
                .thenReturn(new UserAuthority(Optional.empty(), false, true));

        mockMvc.perform(get(ROLE_ENDPOINT, tenantId, userId).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isOk());
        mockMvc.perform(get(AUTHORITY_ENDPOINT, tenantId, userId).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isOk());

        verify(tenantMembershipUseCaseMock).findActiveRole(tenantId, userId);
        verify(tenantMembershipUseCaseMock).getUserAuthority(tenantId, userId);
    }

    @ParameterizedTest
    @MethodSource("authorities")
    void testWhenAuthorityResolved_thenSerializeRoleAndIndependentOrganizationFlags(
            TenantRole role, boolean administrator, boolean creator) throws Exception {
        when(tenantMembershipUseCaseMock.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(new UserAuthority(Optional.ofNullable(role), administrator, creator));
        var roleJson = role == null ? "null" : '"' + role.name() + '"';

        mockMvc.perform(get(AUTHORITY_ENDPOINT, TEST_TENANT_ID, TEST_USER_ID)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(AUTHORITY_RESPONSE.formatted(roleJson, administrator, creator),
                        JsonCompareMode.STRICT));
    }

    @Test
    void testWhenActiveRoleAbsent_thenReturnEmptyNotFound() throws Exception {
        when(tenantMembershipUseCaseMock.findActiveRole(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get(ROLE_ENDPOINT, TEST_TENANT_ID, TEST_USER_ID)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isNotFound())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().string(""));
    }

    @ParameterizedTest
    @MethodSource("acceptedAuthorizations")
    void testWhenBearerSchemeOrLeadingTokenWhitespaceNormalized_thenAllowLookup(String authorization)
            throws Exception {
        when(tenantMembershipUseCaseMock.findActiveRole(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(TenantRole.MEMBER));
        when(tenantMembershipUseCaseMock.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(new UserAuthority(Optional.empty(), false, false));

        for (var endpoint : new String[]{ROLE_ENDPOINT, AUTHORITY_ENDPOINT}) {
            mockMvc.perform(get(endpoint, TEST_TENANT_ID, TEST_USER_ID)
                            .header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isOk());
        }

        verify(tenantMembershipUseCaseMock).findActiveRole(TEST_TENANT_ID, TEST_USER_ID);
        verify(tenantMembershipUseCaseMock).getUserAuthority(TEST_TENANT_ID, TEST_USER_ID);
    }

    @ParameterizedTest
    @MethodSource("rejectedAuthorizations")
    void testWhenServiceCredentialMissingOrInvalid_thenChallengeBeforeUseCase(String authorization) throws Exception {
        for (var endpoint : new String[]{ROLE_ENDPOINT, AUTHORITY_ENDPOINT}) {
            var request = get(endpoint, TEST_TENANT_ID, TEST_USER_ID);
            if (authorization != null) {
                request.header(HttpHeaders.AUTHORIZATION, authorization);
            }
            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER_SCHEME))
                    .andExpect(content().string(""));
        }

        verifyNoInteractions(tenantMembershipUseCaseMock);
    }

    @ParameterizedTest
    @MethodSource("lookupFailures")
    void testWhenLookupFails_thenUseSharedErrorResponse(
            RuntimeException failure, HttpStatus expectedStatus, String errorCode) throws Exception {
        when(tenantMembershipUseCaseMock.findActiveRole(TEST_TENANT_ID, TEST_USER_ID)).thenThrow(failure);
        when(tenantMembershipUseCaseMock.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID)).thenThrow(failure);

        for (var endpoint : new String[]{ROLE_ENDPOINT, AUTHORITY_ENDPOINT}) {
            var request = get(endpoint, TEST_TENANT_ID, TEST_USER_ID)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION);
            var result = mockMvc.perform(request)
                    .andExpect(status().is(expectedStatus.value()))
                    .andExpect(jsonPath(ERROR_CODE_PATH).value(errorCode))
                    .andExpect(jsonPath(ERROR_STATUS_PATH).value(expectedStatus.value()))
                    .andExpect(jsonPath(RESPONSE_PATH).value(
                            endpoint.replace("{tenantId}", TEST_TENANT_ID.toString())
                                    .replace("{userId}", TEST_USER_ID.toString())))
                    .andExpect(jsonPath(DEBUG_MESSAGE_PATH).doesNotExist())
                    .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                    .andExpect(content().string(not(containsString(STORAGE_FAILURE_MESSAGE))))
                    .andReturn();
            assertSame(failure, result.getResolvedException());
        }
    }

    @ParameterizedTest
    @MethodSource("invalidRequestIds")
    void testWhenRequestIdMalformed_thenRejectUuidBindingBeforeUseCase(
            String tenantId, String userId, String parameterName) throws Exception {
        for (var endpoint : new String[]{ROLE_ENDPOINT, AUTHORITY_ENDPOINT}) {
            mockMvc.perform(get(endpoint, tenantId, userId).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath(ERROR_CODE_PATH).value("TYPE_MISMATCH"))
                    .andExpect(jsonPath("$.error.message").value(
                            "Parameter '%s' should be of type 'UUID'".formatted(parameterName)));
        }

        verifyNoInteractions(tenantMembershipUseCaseMock);
    }

    @Test
    void testWhenMethodUnsupported_thenRejectBeforeUseCase() throws Exception {
        for (var endpoint : new String[]{ROLE_ENDPOINT, AUTHORITY_ENDPOINT}) {
            mockMvc.perform(post(endpoint, TEST_TENANT_ID, TEST_USER_ID)
                            .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                    .andExpect(status().isMethodNotAllowed());
        }

        verifyNoInteractions(tenantMembershipUseCaseMock);
    }

    private static Stream<Arguments> requestIds() {
        return Stream.of(
                Arguments.of(TEST_TENANT_ID, OTHER_USER_ID),
                Arguments.of(OTHER_TENANT_ID, TEST_USER_ID));
    }

    private static Stream<Arguments> authorities() {
        return Stream.of(
                Arguments.of(TenantRole.MEMBER, false, false),
                Arguments.of(TenantRole.ADMIN, false, true),
                Arguments.of(TenantRole.OWNER, true, false),
                Arguments.of(TenantRole.MEMBER, true, true),
                Arguments.of(null, false, false),
                Arguments.of(null, true, false),
                Arguments.of(null, false, true),
                Arguments.of(null, true, true));
    }

    private static Stream<String> acceptedAuthorizations() {
        return Stream.of("bEaReR " + SERVICE_TOKEN, BEARER_PREFIX + " \t\u2003" + SERVICE_TOKEN);
    }

    private static Stream<String> rejectedAuthorizations() {
        return Stream.of(null, "", "Basic " + SERVICE_TOKEN, BEARER_SCHEME, BEARER_PREFIX,
                BEARER_PREFIX + "wrong-token", BEARER_PREFIX + "Tenant-service-test-token",
                AUTHORIZATION + SPACE, SPACE + AUTHORIZATION, AUTHORIZATION + "-suffix");
    }

    private static Stream<Arguments> lookupFailures() {
        return Stream.of(
                Arguments.of(new ResourceNotFoundException("Tenant", "id", TEST_TENANT_ID),
                        HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND"),
                Arguments.of(new InvalidRequestException("Lookup parameters are invalid"),
                        HttpStatus.BAD_REQUEST, "INVALID_REQUEST"),
                Arguments.of(new InvalidServiceResponseException("Identity service response is invalid"),
                        HttpStatus.BAD_GATEWAY, "INVALID_SERVICE_RESPONSE"),
                Arguments.of(new DataAccessResourceFailureException(STORAGE_FAILURE_MESSAGE),
                        HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR"));
    }

    private static Stream<Arguments> invalidRequestIds() {
        return Stream.of(
                Arguments.of(NOT_A_UUID, TEST_USER_ID.toString(), TENANT_ID_PARAMETER),
                Arguments.of(TEST_TENANT_ID.toString(), NOT_A_UUID, USER_ID_PARAMETER));
    }
}
