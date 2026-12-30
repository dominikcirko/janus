package janus.tenancy.tenant.adapter.in.web;

import janus.common.exceptionhandler.JanusBaseException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ServiceUnavailableException;
import janus.common.security.authorization.JanusApiScope;
import janus.common.tenancy.TenantRole;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.testhelper.MembershipAccountWebTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.CLIENTS_READ;
import static janus.common.security.authorization.JanusApiScope.TENANTS_READ;
import static janus.common.security.authorization.JanusApiScope.TENANTS_WRITE;
import static janus.tenancy.testdata.MembershipAccountTestData.ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.CALLER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.CALLER_MEMBERSHIP_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.CONFLICT;
import static janus.tenancy.testdata.MembershipAccountTestData.EMAIL;
import static janus.tenancy.testdata.MembershipAccountTestData.EMPTY_JSON;
import static janus.tenancy.testdata.MembershipAccountTestData.ERROR_CODE_PATH;
import static janus.tenancy.testdata.MembershipAccountTestData.EXCESS_QUERY_LENGTH;
import static janus.tenancy.testdata.MembershipAccountTestData.FAILURE_MESSAGE;
import static janus.tenancy.testdata.MembershipAccountTestData.INACTIVE_ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.INSUFFICIENT_SCOPE;
import static janus.tenancy.testdata.MembershipAccountTestData.INVALID_REQUEST;
import static janus.tenancy.testdata.MembershipAccountTestData.INVALID_RESPONSE;
import static janus.tenancy.testdata.MembershipAccountTestData.MAX_QUERY_LENGTH;
import static janus.tenancy.testdata.MembershipAccountTestData.MEMBERSHIP_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.NAME;
import static janus.tenancy.testdata.MembershipAccountTestData.ORGANIZATION_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_EMAIL;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_MEMBERSHIP_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_NAME;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.PICTURE;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY_CHARACTER;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY_PADDING;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY_PARAMETER;
import static janus.tenancy.testdata.MembershipAccountTestData.STRIPPED_QUERY;
import static janus.tenancy.testdata.MembershipAccountTestData.SUSPENDED_MEMBERSHIP_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.SUSPENDED_USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.TENANT_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.UPDATED_METADATA;
import static janus.tenancy.testdata.MembershipAccountTestData.USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.organizationMembership;
import static janus.tenancy.testdata.MembershipAccountTestData.tenantMembership;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class TenantMemberAccountWorkflowIntegrationTest extends MembershipAccountWebTestSupport {

    private static final String COLLECTION = "/api/v1/tenants/" + TENANT_ID + "/memberships";
    private static final String CANDIDATES = "/api/v1/tenants/" + TENANT_ID + "/member-candidates";
    private static final String DETAIL = "/api/v1/tenant-memberships/" + MEMBERSHIP_ID;
    private static final String STATUS_PATH = DETAIL + "/status";
    private static final String CREATE_BODY =
            "{\"userId\":\"%s\",\"role\":\"MEMBER\",\"metadata\":{\"team\":\"platform\"}}".formatted(USER_ID);
    private static final String UPDATE_BODY = "{\"role\":\"ADMIN\",\"metadata\":{\"team\":\"security\"}}";
    private static final String SUSPEND_BODY = "{\"status\":\"SUSPENDED\"}";
    private static final String METADATA_JSON = "{\"team\":\"platform\"}";
    private static final String UPDATED_METADATA_JSON = "{\"team\":\"security\"}";
    private static final String MEMBER_TEMPLATE = """
            {"id":"%s","tenantId":"%s","userId":"%s","role":"%s","status":"%s","metadata":%s,
             "displayName":"%s","email":"%s","pictureUri":"%s"}
            """;
    private static final String MEMBER_JSON = MEMBER_TEMPLATE.formatted(MEMBERSHIP_ID, TENANT_ID, USER_ID,
            TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, METADATA_JSON, NAME, EMAIL, PICTURE);
    private static final String CANDIDATE_JSON = """
            [{"userId":"%s","displayName":"%s","email":"%s","pictureUri":"%s"}]
            """.formatted(USER_ID, NAME, EMAIL, PICTURE);
    private static final String OTHER_MEMBER_JSON = """
            {"id":"%s","tenantId":"%s","userId":"%s","role":"ADMIN","status":"SUSPENDED",
             "metadata":{"team":"platform"},"displayName":"%s","email":"%s","pictureUri":null}
            """.formatted(OTHER_MEMBERSHIP_ID, TENANT_ID, OTHER_USER_ID, OTHER_NAME, OTHER_EMAIL);
    private static final int ONE_LOOKUP = 1;
    private static final int THREE_LOOKUPS = 3;
    private static final List<String> BLANK_QUERIES = Arrays.asList(null, "", " \t ");
    private static final List<Integer> QUERY_LENGTHS = List.of(MAX_QUERY_LENGTH, EXCESS_QUERY_LENGTH);
    private static final List<JanusApiScope> WRONG_SCOPES = List.of(CLIENTS_READ, TENANTS_WRITE);
    private static final List<TenantRole> MANAGERS = List.of(TenantRole.OWNER, TenantRole.ADMIN);
    private static final List<TenantRole> PRIVILEGED_ROLES = List.of(TenantRole.ADMIN, TenantRole.OWNER);
    private static final List<Boolean> ACCOUNT_PRESENT = List.of(true, false);

    @Test
    void testWhenCandidatesRequested_thenRestrictToParentOrganizationAndExcludeActiveAndSuspendedMembers() throws Exception {
        authenticate(TENANTS_READ);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        candidatePool();
        when(accounts.searchAccounts(Set.of(USER_ID), STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));

        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isOk())
                .andExpect(content().json(CANDIDATE_JSON, JsonCompareMode.STRICT));

        verify(accounts).searchAccounts(Set.of(USER_ID), STRIPPED_QUERY);
        verify(organizationMembers).findAllByOrganizationId(ORGANIZATION_ID);
    }

    @ParameterizedTest
    @MethodSource("candidatePermissions")
    void testWhenCallerHasTenantRoleAndStatus_thenEnforceCandidatePrivacy(
            TenantRole role, TenantMembershipStatus membershipStatus, boolean allowed) throws Exception {
        authenticate(TENANTS_READ);
        if (role != null) {
            tenantCaller(role, membershipStatus);
        }
        if (allowed) {
            candidatePool();
            when(accounts.searchAccounts(Set.of(USER_ID), STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));
            mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isOk())
                    .andExpect(content().json(CANDIDATE_JSON, JsonCompareMode.STRICT));
        } else {
            mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isForbidden());
            verifyNoInteractions(accounts, organizationMembers);
            verify(tenants, never()).findOrganizationIdById(any());
        }
    }

    @ParameterizedTest
    @FieldSource("BLANK_QUERIES")
    void testWhenCandidateQueryBlank_thenReturnEmptyOnlyAfterManagerAuthorization(String query) throws Exception {
        authenticate(TENANTS_READ);
        tenantCaller(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE);

        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, query)).andExpect(status().isOk())
                .andExpect(content().json(EMPTY_JSON, JsonCompareMode.STRICT));
        tenantCaller(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE);
        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, query)).andExpect(status().isForbidden());

        verifyNoInteractions(accounts, organizationMembers);
        verify(tenants, never()).findOrganizationIdById(any());
    }

    @ParameterizedTest
    @FieldSource("QUERY_LENGTHS")
    void testWhenCandidateQueryAtLengthBoundary_thenValidateAfterStripping(int length) throws Exception {
        authenticate(TENANTS_READ);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        var query = QUERY_CHARACTER.repeat(length);
        if (length == MAX_QUERY_LENGTH) {
            candidatePool();
            when(accounts.searchAccounts(Set.of(USER_ID), query)).thenReturn(List.of(ACCOUNT));
            mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY_PADDING + query + QUERY_PADDING))
                    .andExpect(status().isOk()).andExpect(content().json(CANDIDATE_JSON, JsonCompareMode.STRICT));
        } else {
            mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, query)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST));
            verifyNoInteractions(accounts);
        }
    }

    @ParameterizedTest
    @FieldSource("WRONG_SCOPES")
    void testWhenCandidateReadScopeMissing_thenDenyBeforeMembershipAndAccountLookups(JanusApiScope scope) throws Exception {
        authenticate(scope);

        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isForbidden())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INSUFFICIENT_SCOPE));

        verifyNoInteractions(tenantMembers, organizationMembers, accounts);
    }

    @ParameterizedTest
    @FieldSource("MANAGERS")
    void testWhenManagerAddsEligibleActiveAccount_thenPersistActiveMembershipAndReuseProfile(TenantRole callerRole) throws Exception {
        authenticate(TENANTS_WRITE);
        tenantCaller(callerRole, TenantMembershipStatus.ACTIVE);
        lockTenant();
        eligibleForCreation();
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT));
        var expected = tenantMembership(null, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE);
        var saved = tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE);
        when(tenantMembers.save(expected)).thenReturn(saved);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated()).andExpect(content().json(MEMBER_JSON, JsonCompareMode.STRICT));

        verify(tenantMembers).save(expected);
        verify(accounts, times(ONE_LOOKUP)).findAccounts(Set.of(USER_ID));
        verifyNoMoreInteractions(accounts);
    }

    @ParameterizedTest
    @FieldSource("PRIVILEGED_ROLES")
    void testWhenTenantAdminTriesAddingPrivilegedMember_thenDenyBeforeAccountDisclosure(TenantRole requestedRole) throws Exception {
        authenticate(TENANTS_WRITE);
        tenantCaller(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE);
        lockTenant();
        var body = "{\"userId\":\"%s\",\"role\":\"%s\",\"metadata\":{}}".formatted(USER_ID, requestedRole);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());

        verifyNoInteractions(accounts, organizationMembers);
        verify(tenantMembers, never()).save(any());
    }

    @Test
    void testWhenCandidateLosesOrganizationMembershipBeforeCreation_thenRejectBeforeAccountLookup() throws Exception {
        authenticate(TENANTS_READ, TENANTS_WRITE);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        candidatePool();
        lockTenant();
        when(accounts.searchAccounts(Set.of(USER_ID), STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));
        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isOk())
                .andExpect(content().json(CANDIDATE_JSON, JsonCompareMode.STRICT));
        when(organizationMembers.existsByOrganizationIdAndUserId(ORGANIZATION_ID, USER_ID)).thenReturn(false);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST));

        verify(accounts, never()).findAccounts(any());
        verify(tenantMembers, never()).save(any());
    }

    @ParameterizedTest
    @FieldSource("ACCOUNT_PRESENT")
    void testWhenCandidateAccountMissingOrInactiveAtCreation_thenRejectWithoutSaving(boolean present) throws Exception {
        authenticate(TENANTS_READ, TENANTS_WRITE);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        candidatePool();
        lockTenant();
        eligibleForCreation();
        when(accounts.searchAccounts(Set.of(USER_ID), STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));
        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isOk());
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(present ? Map.of(USER_ID, INACTIVE_ACCOUNT) : Map.of());

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST));

        verify(tenantMembers, never()).save(any());
    }

    @Test
    void testWhenMembershipAlreadyExists_thenReturnConflictWithoutFetchingAccount() throws Exception {
        authenticate(TENANTS_WRITE);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        lockTenant();
        when(tenantMembers.existsByTenantIdAndUserId(TENANT_ID, USER_ID)).thenReturn(true);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict()).andExpect(jsonPath(ERROR_CODE_PATH).value(CONFLICT));

        verifyNoInteractions(accounts, organizationMembers);
        verify(tenantMembers, never()).save(any());
    }

    @ParameterizedTest
    @MethodSource("directoryFailures")
    void testWhenAccountLookupFails_thenRejectCreationRoleAndStatusChangesBeforeSaving(JanusBaseException failure) throws Exception {
        authenticate(TENANTS_WRITE);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        lockTenant();
        eligibleForCreation();
        storedTenantMembership(tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE));
        when(accounts.findAccounts(Set.of(USER_ID))).thenThrow(failure);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().is(failure.getHttpStatus().value()));
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().is(failure.getHttpStatus().value()))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(failure.getErrorCode()));
        mockMvc.perform(patch(STATUS_PATH).contentType(MediaType.APPLICATION_JSON).content(SUSPEND_BODY))
                .andExpect(status().is(failure.getHttpStatus().value()));

        verify(tenantMembers, never()).save(any());
    }

    @Test
    void testWhenMembersListed_thenBatchProfilesOnceAndKeepSuspendedMembersAndInactiveProfiles() throws Exception {
        authenticate(TENANTS_READ);
        tenantCaller(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE);
        var first = tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE);
        var second = tenantMembership(OTHER_MEMBERSHIP_ID, TENANT_ID, OTHER_USER_ID, TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED);
        when(tenantMembers.findAllByTenantId(TENANT_ID)).thenReturn(List.of(first, second));
        when(accounts.findAccounts(Set.of(USER_ID, OTHER_USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT, OTHER_USER_ID, OTHER_ACCOUNT));

        mockMvc.perform(get(COLLECTION)).andExpect(status().isOk())
                .andExpect(content().json("[%s,%s]".formatted(MEMBER_JSON, OTHER_MEMBER_JSON), JsonCompareMode.STRICT));

        verify(accounts, times(ONE_LOOKUP)).findAccounts(Set.of(USER_ID, OTHER_USER_ID));
        verifyNoMoreInteractions(accounts);
    }

    @Test
    void testWhenMembershipListEmpty_thenSkipAccountService() throws Exception {
        authenticate(TENANTS_READ);
        tenantCaller(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE);
        when(tenantMembers.findAllByTenantId(TENANT_ID)).thenReturn(List.of());

        mockMvc.perform(get(COLLECTION)).andExpect(status().isOk())
                .andExpect(content().json(EMPTY_JSON, JsonCompareMode.STRICT));

        verifyNoInteractions(accounts);
    }

    @Test
    void testWhenAnyListedProfileMissing_thenFailWholeResponseInsteadOfOmittingMember() throws Exception {
        authenticate(TENANTS_READ);
        tenantCaller(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE);
        when(tenantMembers.findAllByTenantId(TENANT_ID)).thenReturn(List.of(
                tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE),
                tenantMembership(OTHER_MEMBERSHIP_ID, TENANT_ID, OTHER_USER_ID, TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED)));
        when(accounts.findAccounts(Set.of(USER_ID, OTHER_USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT));

        mockMvc.perform(get(COLLECTION)).andExpect(status().isBadGateway())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_RESPONSE));
    }

    @Test
    void testWhenExistingProfileInactive_thenRoleUpdateKeepsIdentityStatusAndUpdatedMetadata() throws Exception {
        authenticate(TENANTS_WRITE);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        lockTenant();
        storedTenantMembership(tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED));
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, INACTIVE_ACCOUNT));
        var updated = TenantMembership.builder().id(MEMBERSHIP_ID).tenantId(TENANT_ID).userId(USER_ID)
                .role(TenantRole.ADMIN).status(TenantMembershipStatus.SUSPENDED).metadata(UPDATED_METADATA).build();
        when(tenantMembers.save(updated)).thenReturn(updated);

        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isOk()).andExpect(content().json(MEMBER_TEMPLATE.formatted(
                        MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED,
                        UPDATED_METADATA_JSON, NAME, EMAIL, PICTURE), JsonCompareMode.STRICT));

        verify(tenantMembers).save(updated);
    }

    @Test
    void testWhenExistingProfileInactive_thenAllowDetailAndSuspensionWithProfileFields() throws Exception {
        authenticate(TENANTS_READ, TENANTS_WRITE);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        lockTenant();
        storedTenantMembership(tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE));
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, INACTIVE_ACCOUNT));
        var suspended = tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED);
        when(tenantMembers.save(suspended)).thenReturn(suspended);

        mockMvc.perform(get(DETAIL)).andExpect(status().isOk()).andExpect(content().json(MEMBER_JSON, JsonCompareMode.STRICT));
        mockMvc.perform(patch(STATUS_PATH).contentType(MediaType.APPLICATION_JSON).content(SUSPEND_BODY))
                .andExpect(status().isOk()).andExpect(content().json(MEMBER_TEMPLATE.formatted(
                        MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED,
                        METADATA_JSON, NAME, EMAIL, PICTURE), JsonCompareMode.STRICT));

        verify(tenantMembers).save(suspended);
    }

    @Test
    void testWhenProfileMissing_thenRejectReadsAndChangesButAllowRemovalWithoutIdentity() throws Exception {
        authenticate(TENANTS_READ, TENANTS_WRITE);
        tenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        lockTenant();
        storedTenantMembership(tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE));
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of());

        mockMvc.perform(get(DETAIL)).andExpect(status().isBadGateway());
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isBadGateway()).andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_RESPONSE));
        mockMvc.perform(patch(STATUS_PATH).contentType(MediaType.APPLICATION_JSON).content(SUSPEND_BODY))
                .andExpect(status().isBadGateway());
        verify(tenantMembers, never()).save(any());
        mockMvc.perform(delete(DETAIL)).andExpect(status().isNoContent());
        verify(tenantMembers).deleteById(MEMBERSHIP_ID);
        verify(accounts, times(THREE_LOOKUPS)).findAccounts(Set.of(USER_ID));
    }

    private void candidatePool() {
        when(tenants.findOrganizationIdById(TENANT_ID)).thenReturn(Optional.of(ORGANIZATION_ID));
        when(tenantMembers.findAllByTenantId(TENANT_ID)).thenReturn(List.of(
                tenantMembership(CALLER_MEMBERSHIP_ID, TENANT_ID, CALLER_ID, TenantRole.OWNER, TenantMembershipStatus.ACTIVE),
                tenantMembership(OTHER_MEMBERSHIP_ID, TENANT_ID, OTHER_USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE),
                tenantMembership(SUSPENDED_MEMBERSHIP_ID, TENANT_ID, SUSPENDED_USER_ID, TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED)));
        when(organizationMembers.findAllByOrganizationId(ORGANIZATION_ID)).thenReturn(List.of(
                organizationMembership(CALLER_MEMBERSHIP_ID, ORGANIZATION_ID, CALLER_ID, OrganizationRole.OWNER),
                organizationMembership(OTHER_MEMBERSHIP_ID, ORGANIZATION_ID, OTHER_USER_ID, OrganizationRole.ADMIN),
                organizationMembership(SUSPENDED_MEMBERSHIP_ID, ORGANIZATION_ID, SUSPENDED_USER_ID, OrganizationRole.ADMIN),
                organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN)));
    }

    private void eligibleForCreation() {
        when(tenants.findOrganizationIdById(TENANT_ID)).thenReturn(Optional.of(ORGANIZATION_ID));
        when(organizationMembers.existsByOrganizationIdAndUserId(ORGANIZATION_ID, USER_ID)).thenReturn(true);
    }

    private static Stream<JanusBaseException> directoryFailures() {
        return Stream.of(new ServiceUnavailableException(FAILURE_MESSAGE), new InvalidServiceResponseException(FAILURE_MESSAGE));
    }

    private static Stream<Arguments> candidatePermissions() {
        return Stream.of(Arguments.of(TenantRole.OWNER, TenantMembershipStatus.ACTIVE, true),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE, true),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, false),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.SUSPENDED, false),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED, false),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED, false),
                Arguments.of(null, TenantMembershipStatus.ACTIVE, false));
    }
}
