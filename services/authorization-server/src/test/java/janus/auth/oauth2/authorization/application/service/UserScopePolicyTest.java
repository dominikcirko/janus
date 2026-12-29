package janus.auth.oauth2.authorization.application.service;

import janus.common.security.authorization.JanusApiScope;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.UserAuthority;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.CLIENTS_READ;
import static janus.common.security.authorization.JanusApiScope.CLIENTS_WRITE;
import static janus.common.security.authorization.JanusApiScope.LOGS_READ;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_CREATE;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_READ;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_WRITE;
import static janus.common.security.authorization.JanusApiScope.PASSWORDS_CHANGE;
import static janus.common.security.authorization.JanusApiScope.PASSWORDS_RESET;
import static janus.common.security.authorization.JanusApiScope.PASSWORDS_VERIFY;
import static janus.common.security.authorization.JanusApiScope.TENANTS_READ;
import static janus.common.security.authorization.JanusApiScope.TENANTS_WRITE;
import static janus.common.security.authorization.JanusApiScope.USERS_READ;
import static janus.common.security.authorization.JanusApiScope.USERS_WRITE;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class UserScopePolicyTest {

    private static final Set<JanusApiScope> ORDINARY_USER_SCOPES = Set.of(
            USERS_READ, USERS_WRITE, PASSWORDS_CHANGE, PASSWORDS_VERIFY);
    private static final Set<JanusApiScope> TENANT_ADMINISTRATOR_SCOPES = Set.of(
            USERS_READ, USERS_WRITE, PASSWORDS_CHANGE, PASSWORDS_VERIFY,
            PASSWORDS_RESET, TENANTS_READ, TENANTS_WRITE, CLIENTS_READ, CLIENTS_WRITE, LOGS_READ);
    private static final Set<JanusApiScope> ORGANIZATION_ADMINISTRATOR_SCOPES = Set.of(
            USERS_READ, USERS_WRITE, PASSWORDS_CHANGE, PASSWORDS_VERIFY,
            ORGANIZATIONS_READ, ORGANIZATIONS_WRITE, TENANTS_READ, TENANTS_WRITE);
    private static final Set<JanusApiScope> COMBINED_ADMINISTRATOR_SCOPES = Set.of(
            USERS_READ, USERS_WRITE, PASSWORDS_CHANGE, PASSWORDS_VERIFY, PASSWORDS_RESET,
            ORGANIZATIONS_READ, ORGANIZATIONS_WRITE, TENANTS_READ, TENANTS_WRITE, CLIENTS_READ, CLIENTS_WRITE, LOGS_READ);

    private final UserScopePolicy policy = new UserScopePolicy();

    @ParameterizedTest
    @MethodSource("authorityCases")
    void testWhenAuthorityEvaluated_thenGrantOnlyItsAllowedScopes(
            UserAuthority authority, Set<JanusApiScope> expectedScopes) {
        assertEquals(expectedScopes, policy.allowedScopes(authority));
    }

    @ParameterizedTest
    @MethodSource("authorityCases")
    void testWhenOrganizationCreationApproved_thenAddOnlyOrganizationCreationScope(
            UserAuthority authority, Set<JanusApiScope> expectedScopes) {
        var creator = new UserAuthority(authority.tenantRole(), authority.organizationAdministrator(), true);
        var expected = EnumSet.copyOf(expectedScopes);
        expected.add(ORGANIZATIONS_CREATE);

        assertEquals(expected, policy.allowedScopes(creator));
    }

    @Test
    void testWhenPrivilegedAuthorityCheckedFirst_thenDoNotRetainItsScopesForAnotherUser() {
        policy.allowedScopes(new UserAuthority(Optional.of(TenantRole.OWNER), true, true));

        var ordinaryUser = new UserAuthority(Optional.of(TenantRole.MEMBER), false, false);

        assertEquals(ORDINARY_USER_SCOPES, policy.allowedScopes(ordinaryUser));
    }

    private static Stream<Arguments> authorityCases() {
        return Stream.of(
                Arguments.of(new UserAuthority(Optional.empty(), false, false), ORDINARY_USER_SCOPES),
                Arguments.of(new UserAuthority(Optional.of(TenantRole.MEMBER), false, false), ORDINARY_USER_SCOPES),
                Arguments.of(new UserAuthority(Optional.of(TenantRole.ADMIN), false, false), TENANT_ADMINISTRATOR_SCOPES),
                Arguments.of(new UserAuthority(Optional.of(TenantRole.OWNER), false, false), TENANT_ADMINISTRATOR_SCOPES),
                Arguments.of(new UserAuthority(Optional.empty(), true, false), ORGANIZATION_ADMINISTRATOR_SCOPES),
                Arguments.of(new UserAuthority(Optional.of(TenantRole.MEMBER), true, false), ORGANIZATION_ADMINISTRATOR_SCOPES),
                Arguments.of(new UserAuthority(Optional.of(TenantRole.ADMIN), true, false), COMBINED_ADMINISTRATOR_SCOPES),
                Arguments.of(new UserAuthority(Optional.of(TenantRole.OWNER), true, false), COMBINED_ADMINISTRATOR_SCOPES));
    }
}
