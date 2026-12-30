package janus.tenancy.account.adapter.in.web;

import janus.common.tenancy.TenantRole;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.testhelper.MembershipAccountWebTestSupport;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_READ;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_WRITE;
import static janus.common.security.authorization.JanusApiScope.TENANTS_READ;
import static janus.common.security.authorization.JanusApiScope.TENANTS_WRITE;
import static janus.tenancy.testdata.MembershipAccountTestData.ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.CALLER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.ERROR_CODE_PATH;
import static janus.tenancy.testdata.MembershipAccountTestData.EXCESS_QUERY_LENGTH;
import static janus.tenancy.testdata.MembershipAccountTestData.INSUFFICIENT_SCOPE;
import static janus.tenancy.testdata.MembershipAccountTestData.INVALID_REQUEST;
import static janus.tenancy.testdata.MembershipAccountTestData.INVALID_RESPONSE;
import static janus.tenancy.testdata.MembershipAccountTestData.MAX_QUERY_LENGTH;
import static janus.tenancy.testdata.MembershipAccountTestData.MEMBERSHIP_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.ORGANIZATION_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_MEMBERSHIP_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY_CHARACTER;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY_PARAMETER;
import static janus.tenancy.testdata.MembershipAccountTestData.TENANT_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.organizationMembership;
import static janus.tenancy.testdata.MembershipAccountTestData.tenantMembership;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class MembershipListSearchIntegrationTest extends MembershipAccountWebTestSupport {

    private static final UUID NULL_NAME_USER_ID = UUID.fromString("fbdc5088-f2b6-4593-b18b-8fa038046f91");
    private static final UUID NULL_NAME_MEMBERSHIP_ID = UUID.fromString("302042c1-7433-49cf-89cb-567141f55586");
    private static final String ORGANIZATION_ENDPOINT = "/api/v1/organizations/" + ORGANIZATION_ID + "/memberships";
    private static final String TENANT_ENDPOINT = "/api/v1/tenants/" + TENANT_ID + "/memberships";
    private static final String USER_IDS = "$[*].userId";
    private static final String LITERAL_EMAIL = "literal_%@example.test";
    private static final String BLANK = " \t\u2003 ";
    private static final String EMPTY = "";
    private static final String DOMAIN_QUERY = " EXAMPLE.TEST ";
    private static final String EMAIL_QUERY = " BLAIR@ ";
    private static final String LITERAL_EMAIL_QUERY = "LITERAL_%";
    private static final String PERCENT_QUERY = "%";
    private static final String UNDERSCORE_QUERY = "_";
    private static final String REGEX_QUERY = ".*";
    private static final String ROLE_QUERY = "OWNER";
    private static final String STATUS_QUERY = "SUSPENDED";
    private static final String NO_MATCH_QUERY = "unmatched-query";
    private static final String PADDING = " \u2003 ";
    private static final MemberAccount NULL_NAME_ACCOUNT = new MemberAccount(NULL_NAME_USER_ID, null, LITERAL_EMAIL, null, true);
    private static final List<UUID> ALL_IDS = List.of(USER_ID, OTHER_USER_ID, NULL_NAME_USER_ID);
    private static final Set<UUID> PROFILE_IDS = Set.copyOf(ALL_IDS);
    private static final List<ListKind> KINDS = List.of(ListKind.values());

    @ParameterizedTest
    @MethodSource("searchCases")
    void testWhenQueryProvided_thenFilterByProfileNameOrEmailWithoutDroppingInactiveMembers(
            ListKind kind, String query, List<UUID> expected) throws Exception {
        prepareMembers(kind);

        mockMvc.perform(get(endpoint(kind)).param(QUERY_PARAMETER, query)).andExpect(status().isOk())
                .andExpect(jsonPath(USER_IDS).value(is(expected.stream().map(UUID::toString).toList())));

        verify(accounts).findAccounts(PROFILE_IDS);
        verifyNoMoreInteractions(accounts);
    }

    @ParameterizedTest
    @FieldSource("KINDS")
    void testWhenQueryTooLong_thenRejectBeforeLoadingMembersOrProfiles(ListKind kind) throws Exception {
        prepareMembers(kind);

        mockMvc.perform(get(endpoint(kind)).param(QUERY_PARAMETER, QUERY_CHARACTER.repeat(EXCESS_QUERY_LENGTH)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST));

        verifyNoMemberDataLoaded();
    }

    @ParameterizedTest
    @FieldSource("KINDS")
    void testWhenReadScopeMissing_thenSearchCannotBypassScopeCheck(ListKind kind) throws Exception {
        prepareMembers(kind);
        authenticate(kind == ListKind.ORGANIZATION ? ORGANIZATIONS_WRITE : TENANTS_WRITE);

        mockMvc.perform(get(endpoint(kind)).param(QUERY_PARAMETER, QUERY)).andExpect(status().isForbidden())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INSUFFICIENT_SCOPE));

        verifyNoMemberDataLoaded();
    }

    @ParameterizedTest
    @FieldSource("KINDS")
    void testWhenCallerLacksMembershipListAccess_thenDenyBeforeSearchingProfiles(ListKind kind) throws Exception {
        prepareMembers(kind);
        if (kind == ListKind.ORGANIZATION) {
            when(organizationMembers.findByOrganizationIdAndUserId(ORGANIZATION_ID, CALLER_ID)).thenReturn(Optional.empty());
        } else {
            tenantCaller(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE);
        }

        mockMvc.perform(get(endpoint(kind)).param(QUERY_PARAMETER, QUERY)).andExpect(status().isForbidden());

        verifyNoMemberDataLoaded();
    }

    @ParameterizedTest
    @FieldSource("KINDS")
    void testWhenProfileMissingDespiteNonmatchingQuery_thenReportFailureInsteadOfHidingMember(ListKind kind) throws Exception {
        prepareMembers(kind);
        when(accounts.findAccounts(PROFILE_IDS)).thenReturn(Map.of(USER_ID, ACCOUNT, NULL_NAME_USER_ID, NULL_NAME_ACCOUNT));

        mockMvc.perform(get(endpoint(kind)).param(QUERY_PARAMETER, NO_MATCH_QUERY)).andExpect(status().isBadGateway())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_RESPONSE));
    }

    @ParameterizedTest
    @FieldSource("KINDS")
    void testWhenMembershipCollectionEmpty_thenReturnEmptySearchWithoutDirectoryCall(ListKind kind) throws Exception {
        prepareMembers(kind);
        if (kind == ListKind.ORGANIZATION) {
            when(organizationMembers.findAllByOrganizationId(ORGANIZATION_ID)).thenReturn(List.of());
        } else {
            when(tenantMembers.findAllByTenantId(TENANT_ID)).thenReturn(List.of());
        }

        mockMvc.perform(get(endpoint(kind)).param(QUERY_PARAMETER, QUERY)).andExpect(status().isOk())
                .andExpect(jsonPath(USER_IDS).isEmpty());

        verifyNoInteractions(accounts);
    }

    private void prepareMembers(ListKind kind) {
        if (kind == ListKind.ORGANIZATION) {
            authenticate(ORGANIZATIONS_READ);
            organizationCaller(OrganizationRole.ADMIN);
            when(organizationMembers.findAllByOrganizationId(ORGANIZATION_ID)).thenReturn(List.of(
                    organizationMembership(MEMBERSHIP_ID, ORGANIZATION_ID, USER_ID, OrganizationRole.ADMIN),
                    organizationMembership(OTHER_MEMBERSHIP_ID, ORGANIZATION_ID, OTHER_USER_ID, OrganizationRole.OWNER),
                    organizationMembership(NULL_NAME_MEMBERSHIP_ID, ORGANIZATION_ID, NULL_NAME_USER_ID, OrganizationRole.ADMIN)));
        } else {
            authenticate(TENANTS_READ);
            tenantCaller(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE);
            when(tenantMembers.findAllByTenantId(TENANT_ID)).thenReturn(List.of(
                    tenantMembership(MEMBERSHIP_ID, TENANT_ID, USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE),
                    tenantMembership(OTHER_MEMBERSHIP_ID, TENANT_ID, OTHER_USER_ID, TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED),
                    tenantMembership(NULL_NAME_MEMBERSHIP_ID, TENANT_ID, NULL_NAME_USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE)));
        }
        when(accounts.findAccounts(PROFILE_IDS)).thenReturn(Map.of(USER_ID, ACCOUNT, OTHER_USER_ID, OTHER_ACCOUNT,
                NULL_NAME_USER_ID, NULL_NAME_ACCOUNT));
    }

    private void verifyNoMemberDataLoaded() {
        verifyNoInteractions(accounts);
        verify(organizationMembers, never()).findAllByOrganizationId(any());
        verify(tenantMembers, never()).findAllByTenantId(any());
    }

    private static String endpoint(ListKind kind) {
        return kind == ListKind.ORGANIZATION ? ORGANIZATION_ENDPOINT : TENANT_ENDPOINT;
    }

    private static Stream<Arguments> searchCases() {
        return Arrays.stream(ListKind.values()).flatMap(kind -> Stream.of(
                Arguments.of(kind, QUERY, List.of(USER_ID)),
                Arguments.of(kind, EMAIL_QUERY, List.of(OTHER_USER_ID)),
                Arguments.of(kind, DOMAIN_QUERY, ALL_IDS),
                Arguments.of(kind, LITERAL_EMAIL_QUERY, List.of(NULL_NAME_USER_ID)),
                Arguments.of(kind, PERCENT_QUERY, List.of(NULL_NAME_USER_ID)),
                Arguments.of(kind, UNDERSCORE_QUERY, List.of(NULL_NAME_USER_ID)),
                Arguments.of(kind, REGEX_QUERY, List.of()),
                Arguments.of(kind, ROLE_QUERY, List.of()),
                Arguments.of(kind, STATUS_QUERY, List.of()),
                Arguments.of(kind, NO_MATCH_QUERY, List.of()),
                Arguments.of(kind, null, ALL_IDS),
                Arguments.of(kind, EMPTY, ALL_IDS),
                Arguments.of(kind, BLANK, ALL_IDS),
                Arguments.of(kind, PADDING + QUERY_CHARACTER.repeat(MAX_QUERY_LENGTH) + PADDING, List.of())));
    }

    private enum ListKind {
        ORGANIZATION, TENANT
    }
}
