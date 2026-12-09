package janus.tenancy.tenant.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.tenancy.TenantRole;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_MEMBERSHIP_ID;
import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.tenant.testdata.TenantTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TenantAccessTest {

    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String STRING_PRINCIPAL = TEST_USER_ID.toString();

    @Mock
    private TenantMembershipRepository membershipRepositoryMock;

    private TenantAccess access;

    @BeforeEach
    void setUp() {
        access = new TenantAccess(membershipRepositoryMock);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @MethodSource("rolePolicies")
    void testWhenMembershipHasRoleAndStatus_thenApplyResourcePolicies(
            TenantRole role, TenantMembershipStatus status, boolean readable, boolean manageable, boolean owner) {
        var authentication = authenticated(TEST_USER_ID);
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership(TEST_TENANT_ID, TEST_USER_ID, role, status)));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        assertEquals(readable, access.canRead(TEST_TENANT_ID, authentication));
        assertEquals(manageable, access.canManageSettings(TEST_TENANT_ID, authentication));
        assertEquals(manageable, access.canManageMembers(TEST_TENANT_ID, authentication));
        assertEquals(owner, access.isOwner(TEST_TENANT_ID, authentication));
        if (owner) {
            access.requireOwner(TEST_TENANT_ID);
        } else {
            assertThrows(ForbiddenException.class, () -> access.requireOwner(TEST_TENANT_ID));
        }
    }

    @ParameterizedTest
    @MethodSource("memberManagementPolicies")
    void testWhenMembershipChangeRequested_thenEnforceCallerAndTargetRoles(
            TenantRole callerRole, TenantRole currentRole, TenantRole requestedRole, boolean allowed) {
        SecurityContextHolder.getContext().setAuthentication(authenticated(TEST_USER_ID));
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership(TEST_TENANT_ID, TEST_USER_ID,
                        callerRole, TenantMembershipStatus.ACTIVE)));

        if (allowed) {
            access.requireMemberManagement(TEST_TENANT_ID, currentRole, requestedRole);
        } else {
            assertThrows(ForbiddenException.class,
                    () -> access.requireMemberManagement(TEST_TENANT_ID, currentRole, requestedRole));
        }
    }

    @ParameterizedTest
    @MethodSource("invalidAuthentications")
    void testWhenAuthenticationInvalid_thenDenyWithoutRepositoryAccess(Authentication authentication) {
        SecurityContextHolder.getContext().setAuthentication(authentication);

        assertFalse(access.canRead(TEST_TENANT_ID, authentication));
        assertFalse(access.canManageSettings(TEST_TENANT_ID, authentication));
        assertFalse(access.canManageMembers(TEST_TENANT_ID, authentication));
        assertFalse(access.isOwner(TEST_TENANT_ID, authentication));
        assertThrows(ForbiddenException.class, () -> access.requireOwner(TEST_TENANT_ID));
        assertThrows(ForbiddenException.class,
                () -> access.requireMemberManagement(TEST_TENANT_ID, TenantRole.MEMBER, TenantRole.MEMBER));
        verifyNoInteractions(membershipRepositoryMock);
    }

    @Test
    void testWhenTenantMissing_thenDenyWithoutRepositoryAccess() {
        var authentication = authenticated(TEST_USER_ID);

        assertFalse(access.canRead(null, authentication));
        assertFalse(access.canManageSettings(null, authentication));
        assertFalse(access.canManageMembers(null, authentication));
        assertFalse(access.isOwner(null, authentication));
        verifyNoInteractions(membershipRepositoryMock);
    }

    @ParameterizedTest
    @MethodSource("ownMembershipReadPolicies")
    void testWhenCallerReadsOwnMembership_thenRequireActiveTarget(
            TenantMembershipStatus status, boolean allowed) {
        var authentication = authenticated(TEST_USER_ID);
        when(membershipRepositoryMock.findById(TEST_MEMBERSHIP_ID))
                .thenReturn(Optional.of(membership(TEST_TENANT_ID, TEST_USER_ID, TenantRole.MEMBER, status)));

        assertEquals(allowed, access.canReadMembership(TEST_MEMBERSHIP_ID, authentication));
    }

    @Test
    void testWhenActiveAdministratorReadsSuspendedTarget_thenAllowInSameTenant() {
        when(membershipRepositoryMock.findById(TEST_MEMBERSHIP_ID))
                .thenReturn(Optional.of(membership(TEST_TENANT_ID, OTHER_USER_ID,
                        TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED)));
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership(TEST_TENANT_ID, TEST_USER_ID,
                        TenantRole.ADMIN, TenantMembershipStatus.ACTIVE)));

        assertTrue(access.canReadMembership(TEST_MEMBERSHIP_ID, authenticated(TEST_USER_ID)));
    }

    @Test
    void testWhenAdministratorBelongsToDifferentTenant_thenDenyTargetMembershipRead() {
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership(TEST_TENANT_ID, TEST_USER_ID,
                        TenantRole.ADMIN, TenantMembershipStatus.ACTIVE)));
        when(membershipRepositoryMock.findById(TEST_MEMBERSHIP_ID))
                .thenReturn(Optional.of(membership(OTHER_TENANT_ID, OTHER_USER_ID,
                        TenantRole.MEMBER, TenantMembershipStatus.ACTIVE)));

        assertTrue(access.canManageMembers(TEST_TENANT_ID, authenticated(TEST_USER_ID)));
        assertFalse(access.canReadMembership(TEST_MEMBERSHIP_ID, authenticated(TEST_USER_ID)));

        verify(membershipRepositoryMock).findByTenantIdAndUserId(OTHER_TENANT_ID, TEST_USER_ID);
    }

    @Test
    void testWhenMembershipMissing_thenDenyRead() {
        assertFalse(access.canReadMembership(TEST_MEMBERSHIP_ID, authenticated(TEST_USER_ID)));
    }

    @Test
    void testWhenOwnerSuspended_thenDenyMembershipMutation() {
        SecurityContextHolder.getContext().setAuthentication(authenticated(TEST_USER_ID));
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership(TEST_TENANT_ID, TEST_USER_ID,
                        TenantRole.OWNER, TenantMembershipStatus.SUSPENDED)));

        assertThrows(ForbiddenException.class,
                () -> access.requireMemberManagement(TEST_TENANT_ID, TenantRole.MEMBER, TenantRole.MEMBER));
    }

    private static TenantMembership membership(UUID tenantId, UUID userId,
            TenantRole role, TenantMembershipStatus status) {
        return TenantMembership.builder()
                .id(TEST_MEMBERSHIP_ID)
                .tenantId(tenantId)
                .userId(userId)
                .role(role)
                .status(status)
                .metadata(Map.of())
                .build();
    }

    private static Authentication authenticated(Object principal) {
        return new PreAuthenticatedAuthenticationToken(principal, null, List.of());
    }

    private static Stream<Arguments> rolePolicies() {
        return Stream.of(
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.ACTIVE, true, true, true),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE, true, true, false),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, true, false, false),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.SUSPENDED, false, false, false),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED, false, false, false),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED, false, false, false));
    }

    private static Stream<Arguments> memberManagementPolicies() {
        return Stream.of(
                Arguments.of(TenantRole.OWNER, null, TenantRole.OWNER, true),
                Arguments.of(TenantRole.OWNER, TenantRole.OWNER, TenantRole.ADMIN, true),
                Arguments.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MEMBER, true),
                Arguments.of(TenantRole.OWNER, TenantRole.MEMBER, TenantRole.OWNER, true),
                Arguments.of(TenantRole.ADMIN, null, TenantRole.MEMBER, true),
                Arguments.of(TenantRole.ADMIN, TenantRole.MEMBER, TenantRole.MEMBER, true),
                Arguments.of(TenantRole.ADMIN, null, TenantRole.ADMIN, false),
                Arguments.of(TenantRole.ADMIN, null, TenantRole.OWNER, false),
                Arguments.of(TenantRole.ADMIN, TenantRole.MEMBER, TenantRole.ADMIN, false),
                Arguments.of(TenantRole.ADMIN, TenantRole.MEMBER, TenantRole.OWNER, false),
                Arguments.of(TenantRole.ADMIN, TenantRole.ADMIN, TenantRole.MEMBER, false),
                Arguments.of(TenantRole.ADMIN, TenantRole.OWNER, TenantRole.MEMBER, false),
                Arguments.of(TenantRole.MEMBER, null, TenantRole.MEMBER, false),
                Arguments.of(TenantRole.MEMBER, TenantRole.MEMBER, TenantRole.MEMBER, false),
                Arguments.of(TenantRole.MEMBER, TenantRole.ADMIN, TenantRole.MEMBER, false),
                Arguments.of(TenantRole.MEMBER, TenantRole.OWNER, TenantRole.MEMBER, false));
    }

    private static Stream<Arguments> ownMembershipReadPolicies() {
        return Stream.of(
                Arguments.of(TenantMembershipStatus.ACTIVE, true),
                Arguments.of(TenantMembershipStatus.SUSPENDED, false));
    }

    private static Stream<Arguments> invalidAuthentications() {
        return Stream.of(
                Arguments.of((Authentication) null),
                Arguments.of(new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null)),
                Arguments.of(authenticated(STRING_PRINCIPAL)));
    }
}
