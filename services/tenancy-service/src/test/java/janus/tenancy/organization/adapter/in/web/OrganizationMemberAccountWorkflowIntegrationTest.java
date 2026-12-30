package janus.tenancy.organization.adapter.in.web;

import janus.common.exceptionhandler.JanusBaseException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ServiceUnavailableException;
import janus.common.security.authorization.JanusApiScope;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.testhelper.MembershipAccountWebTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.CLIENTS_READ;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_READ;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_WRITE;
import static janus.tenancy.testdata.MembershipAccountTestData.ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.CALLER_ID;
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
import static janus.tenancy.testdata.MembershipAccountTestData.USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.organizationMembership;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class OrganizationMemberAccountWorkflowIntegrationTest extends MembershipAccountWebTestSupport {

    private static final String COLLECTION = "/api/v1/organizations/" + ORGANIZATION_ID + "/memberships";
    private static final String CANDIDATES = "/api/v1/organizations/" + ORGANIZATION_ID + "/member-candidates";
    private static final String DETAIL = "/api/v1/organization-memberships/" + MEMBERSHIP_ID;
    private static final String CREATE_BODY = "{\"userId\":\"%s\",\"role\":\"ADMIN\"}".formatted(USER_ID);
    private static final String UPDATE_BODY = "{\"role\":\"OWNER\"}";
    private static final String MEMBER_TEMPLATE = """
            {"id":"%s","organizationId":"%s","userId":"%s","role":"%s",
             "displayName":"%s","email":"%s","pictureUri":"%s"}
            """;
    private static final String MEMBER_JSON = MEMBER_TEMPLATE.formatted(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID,
            OrganizationRole.ADMIN, NAME, EMAIL, PICTURE);
    private static final String CANDIDATE_JSON = """
            [{"userId":"%s","displayName":"%s","email":"%s","pictureUri":"%s"}]
            """.formatted(USER_ID, NAME, EMAIL, PICTURE);
    private static final String OTHER_MEMBER_JSON = """
            {"id":"%s","organizationId":"%s","userId":"%s","role":"OWNER",
             "displayName":"%s","email":"%s","pictureUri":null}
            """.formatted(OTHER_MEMBERSHIP_ID, ORGANIZATION_ID, OTHER_USER_ID, OTHER_NAME, OTHER_EMAIL);
    private static final int ONE_LOOKUP = 1;
    private static final List<String> BLANK_QUERIES = Arrays.asList(null, "", " \t ");
    private static final List<Integer> QUERY_LENGTHS = List.of(MAX_QUERY_LENGTH, EXCESS_QUERY_LENGTH);
    private static final List<JanusApiScope> WRONG_SCOPES = List.of(CLIENTS_READ, ORGANIZATIONS_WRITE);
    private static final List<OrganizationRole> NON_OWNER_ROLES = Arrays.asList(OrganizationRole.ADMIN, null);
    private static final List<Boolean> ACCOUNT_PRESENT = List.of(true, false);

    @Test
    void testWhenOwnerSearchesCandidates_thenExcludeAllExistingMembersAndExposeOnlySummaryFields() throws Exception {
        authenticate(ORGANIZATIONS_READ);
        organizationCaller(OrganizationRole.OWNER);
        var existing = Set.of(CALLER_ID, OTHER_USER_ID);
        when(organizationMembers.findUserIdsByOrganizationId(ORGANIZATION_ID)).thenReturn(existing);
        when(accounts.searchAccountsExcluding(existing, STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));

        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isOk())
                .andExpect(content().json(CANDIDATE_JSON, JsonCompareMode.STRICT));

        verify(accounts).searchAccountsExcluding(existing, STRIPPED_QUERY);
    }

    @ParameterizedTest
    @FieldSource("BLANK_QUERIES")
    void testWhenCandidateQueryBlank_thenReturnEmptyOnlyAfterOwnerAuthorization(String query) throws Exception {
        authenticate(ORGANIZATIONS_READ);
        organizationCaller(OrganizationRole.OWNER);

        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, query)).andExpect(status().isOk())
                .andExpect(content().json(EMPTY_JSON, JsonCompareMode.STRICT));
        organizationCaller(OrganizationRole.ADMIN);
        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, query)).andExpect(status().isForbidden());

        verifyNoInteractions(accounts);
        verify(organizationMembers, never()).findUserIdsByOrganizationId(any());
    }

    @ParameterizedTest
    @FieldSource("QUERY_LENGTHS")
    void testWhenCandidateQueryAtLengthBoundary_thenValidateAfterStripping(int length) throws Exception {
        authenticate(ORGANIZATIONS_READ);
        organizationCaller(OrganizationRole.OWNER);
        var query = QUERY_CHARACTER.repeat(length);
        if (length == MAX_QUERY_LENGTH) {
            when(organizationMembers.findUserIdsByOrganizationId(ORGANIZATION_ID)).thenReturn(Set.of());
            when(accounts.searchAccountsExcluding(Set.of(), query)).thenReturn(List.of(ACCOUNT));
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

        verifyNoInteractions(organizationMembers, accounts);
    }

    @ParameterizedTest
    @FieldSource("NON_OWNER_ROLES")
    void testWhenCallerNotOrganizationOwner_thenDenyGlobalAccountSearch(OrganizationRole role) throws Exception {
        authenticate(ORGANIZATIONS_READ);
        if (role != null) {
            organizationCaller(role);
        }

        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isForbidden());

        verifyNoInteractions(accounts);
        verify(organizationMembers, never()).findUserIdsByOrganizationId(any());
    }

    @Test
    void testWhenOwnerAddsActiveAccount_thenPersistRequestedMembershipAndReuseValidatedProfile() throws Exception {
        authenticate(ORGANIZATIONS_WRITE);
        organizationCaller(OrganizationRole.OWNER);
        lockOrganization();
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT));
        var expected = organizationMembership(null, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN);
        var saved = organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN);
        when(organizationMembers.save(expected)).thenReturn(saved);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated()).andExpect(content().json(MEMBER_JSON, JsonCompareMode.STRICT));

        verify(organizationMembers).save(expected);
        verify(accounts, times(ONE_LOOKUP)).findAccounts(Set.of(USER_ID));
        verifyNoMoreInteractions(accounts);
    }

    @ParameterizedTest
    @FieldSource("ACCOUNT_PRESENT")
    void testWhenPreviouslyFoundCandidateMissingOrInactiveAtCreation_thenRejectWithoutSaving(boolean present) throws Exception {
        authenticate(ORGANIZATIONS_READ, ORGANIZATIONS_WRITE);
        organizationCaller(OrganizationRole.OWNER);
        lockOrganization();
        when(organizationMembers.findUserIdsByOrganizationId(ORGANIZATION_ID)).thenReturn(Set.of(CALLER_ID));
        when(accounts.searchAccountsExcluding(Set.of(CALLER_ID), STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));
        mockMvc.perform(get(CANDIDATES).param(QUERY_PARAMETER, QUERY)).andExpect(status().isOk())
                .andExpect(content().json(CANDIDATE_JSON, JsonCompareMode.STRICT));
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(present ? Map.of(USER_ID, INACTIVE_ACCOUNT) : Map.of());

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST));

        verify(organizationMembers, never()).save(any());
    }

    @Test
    void testWhenMemberAlreadyExists_thenReturnConflictWithoutFetchingProfile() throws Exception {
        authenticate(ORGANIZATIONS_WRITE);
        organizationCaller(OrganizationRole.OWNER);
        lockOrganization();
        when(organizationMembers.existsByOrganizationIdAndUserId(ORGANIZATION_ID, USER_ID)).thenReturn(true);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict()).andExpect(jsonPath(ERROR_CODE_PATH).value(CONFLICT));

        verifyNoInteractions(accounts);
        verify(organizationMembers, never()).save(any());
    }

    @ParameterizedTest
    @MethodSource("directoryFailures")
    void testWhenAccountLookupFails_thenRejectCreationAndUpdateBeforeSaving(JanusBaseException failure) throws Exception {
        authenticate(ORGANIZATIONS_WRITE);
        organizationCaller(OrganizationRole.OWNER);
        lockOrganization();
        storedOrganizationMembership(organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN));
        when(accounts.findAccounts(Set.of(USER_ID))).thenThrow(failure);

        mockMvc.perform(post(COLLECTION).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().is(failure.getHttpStatus().value()))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(failure.getErrorCode()));
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().is(failure.getHttpStatus().value()))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(failure.getErrorCode()));

        verify(organizationMembers, never()).save(any());
    }

    @Test
    void testWhenMembersListed_thenFetchOneProfileBatchAndKeepInactiveExistingAccount() throws Exception {
        authenticate(ORGANIZATIONS_READ);
        organizationCaller(OrganizationRole.ADMIN);
        var first = organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN);
        var second = organizationMembership(OTHER_MEMBERSHIP_ID, ORGANIZATION_ID, OTHER_USER_ID, OrganizationRole.OWNER);
        when(organizationMembers.findAllByOrganizationId(ORGANIZATION_ID)).thenReturn(List.of(first, second));
        when(accounts.findAccounts(Set.of(USER_ID, OTHER_USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT, OTHER_USER_ID, OTHER_ACCOUNT));

        mockMvc.perform(get(COLLECTION)).andExpect(status().isOk())
                .andExpect(content().json("[%s,%s]".formatted(MEMBER_JSON, OTHER_MEMBER_JSON), JsonCompareMode.STRICT));

        verify(accounts, times(ONE_LOOKUP)).findAccounts(Set.of(USER_ID, OTHER_USER_ID));
        verifyNoMoreInteractions(accounts);
    }

    @Test
    void testWhenMembershipListEmpty_thenSkipAccountService() throws Exception {
        authenticate(ORGANIZATIONS_READ);
        organizationCaller(OrganizationRole.ADMIN);
        when(organizationMembers.findAllByOrganizationId(ORGANIZATION_ID)).thenReturn(List.of());

        mockMvc.perform(get(COLLECTION)).andExpect(status().isOk())
                .andExpect(content().json(EMPTY_JSON, JsonCompareMode.STRICT));

        verifyNoInteractions(accounts);
    }

    @Test
    void testWhenAnyListedProfileMissing_thenFailWholeResponseInsteadOfOmittingMember() throws Exception {
        authenticate(ORGANIZATIONS_READ);
        organizationCaller(OrganizationRole.ADMIN);
        when(organizationMembers.findAllByOrganizationId(ORGANIZATION_ID)).thenReturn(List.of(
                organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN),
                organizationMembership(OTHER_MEMBERSHIP_ID, ORGANIZATION_ID, OTHER_USER_ID, OrganizationRole.OWNER)));
        when(accounts.findAccounts(Set.of(USER_ID, OTHER_USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT));

        mockMvc.perform(get(COLLECTION)).andExpect(status().isBadGateway())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_RESPONSE));
    }

    @Test
    void testWhenExistingProfileInactive_thenAllowDetailAndRoleUpdateWithProfileFields() throws Exception {
        authenticate(ORGANIZATIONS_READ, ORGANIZATIONS_WRITE);
        organizationCaller(OrganizationRole.OWNER);
        lockOrganization();
        storedOrganizationMembership(organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN));
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, INACTIVE_ACCOUNT));
        var updated = organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.OWNER);
        when(organizationMembers.save(updated)).thenReturn(updated);

        mockMvc.perform(get(DETAIL)).andExpect(status().isOk()).andExpect(content().json(MEMBER_JSON, JsonCompareMode.STRICT));
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isOk()).andExpect(content().json(MEMBER_TEMPLATE.formatted(
                        MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.OWNER, NAME, EMAIL, PICTURE), JsonCompareMode.STRICT));

        verify(organizationMembers).save(updated);
    }

    @Test
    void testWhenProfileMissing_thenRejectDetailAndUpdateButAllowRemovalWithoutIdentity() throws Exception {
        authenticate(ORGANIZATIONS_READ, ORGANIZATIONS_WRITE);
        organizationCaller(OrganizationRole.OWNER);
        lockOrganization();
        storedOrganizationMembership(organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN));
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of());

        mockMvc.perform(get(DETAIL)).andExpect(status().isBadGateway())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_RESPONSE));
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isBadGateway()).andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_RESPONSE));
        verify(organizationMembers, never()).save(any());
        mockMvc.perform(delete(DETAIL)).andExpect(status().isNoContent());
        verify(organizationMembers).deleteById(MEMBERSHIP_ID);
    }

    private static Stream<JanusBaseException> directoryFailures() {
        return Stream.of(new ServiceUnavailableException(FAILURE_MESSAGE), new InvalidServiceResponseException(FAILURE_MESSAGE));
    }
}
