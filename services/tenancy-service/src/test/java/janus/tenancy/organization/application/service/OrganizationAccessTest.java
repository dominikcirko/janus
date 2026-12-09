package janus.tenancy.organization.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory.TEST_MEMBERSHIP_ID;
import static janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.organization.testdata.OrganizationTestDataFactory.TEST_ORGANIZATION_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class OrganizationAccessTest {

    private static final UUID OTHER_ORGANIZATION_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String STRING_PRINCIPAL = TEST_USER_ID.toString();

    @Mock
    private OrganizationMembershipRepository membershipRepositoryMock;
    @Mock
    private OrganizationCreationPermissionRepository creationPermissionRepositoryMock;

    private OrganizationAccess access;

    @BeforeEach
    void setUp() {
        access = new OrganizationAccess(membershipRepositoryMock, creationPermissionRepositoryMock);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(OrganizationRole.class)
    void testWhenOrganizationMembershipExists_thenApplyRolePermissions(OrganizationRole role) {
        var authentication = authenticated(TEST_USER_ID);
        var membership = OrganizationMembership.builder()
                .id(TEST_MEMBERSHIP_ID)
                .organizationId(TEST_ORGANIZATION_ID)
                .userId(TEST_USER_ID)
                .role(role)
                .build();
        when(membershipRepositoryMock.findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        assertTrue(access.canRead(TEST_ORGANIZATION_ID, authentication));
        assertTrue(access.canManageSettings(TEST_ORGANIZATION_ID, authentication));
        assertTrue(access.canManageTenants(TEST_ORGANIZATION_ID, authentication));
        assertEquals(role == OrganizationRole.OWNER, access.isOwner(TEST_ORGANIZATION_ID, authentication));
        if (role == OrganizationRole.OWNER) {
            access.requireOwner(TEST_ORGANIZATION_ID);
        } else {
            assertThrows(ForbiddenException.class, () -> access.requireOwner(TEST_ORGANIZATION_ID));
        }
        verifyNoInteractions(creationPermissionRepositoryMock);
    }

    @ParameterizedTest
    @MethodSource("creationPermissions")
    void testWhenAuthenticatedUserRequestsCreation_thenRequireExplicitGrant(boolean granted) {
        when(creationPermissionRepositoryMock.existsByUserId(TEST_USER_ID)).thenReturn(granted);

        assertEquals(granted, access.canCreate(authenticated(TEST_USER_ID)));

        verify(creationPermissionRepositoryMock).existsByUserId(TEST_USER_ID);
        verifyNoInteractions(membershipRepositoryMock);
    }

    @ParameterizedTest
    @MethodSource("invalidAuthentications")
    void testWhenAuthenticationInvalid_thenDenyAllPoliciesWithoutRepositoryAccess(Authentication authentication) {
        SecurityContextHolder.getContext().setAuthentication(authentication);

        assertFalse(access.canCreate(authentication));
        assertFalse(access.canRead(TEST_ORGANIZATION_ID, authentication));
        assertFalse(access.canManageSettings(TEST_ORGANIZATION_ID, authentication));
        assertFalse(access.canManageTenants(TEST_ORGANIZATION_ID, authentication));
        assertFalse(access.isOwner(TEST_ORGANIZATION_ID, authentication));
        assertThrows(ForbiddenException.class, access::currentUserId);
        assertThrows(ForbiddenException.class, () -> access.requireOwner(TEST_ORGANIZATION_ID));
        verifyNoInteractions(membershipRepositoryMock, creationPermissionRepositoryMock);
    }

    @Test
    void testWhenOrganizationMissing_thenDenyWithoutRepositoryAccess() {
        var authentication = authenticated(TEST_USER_ID);

        assertFalse(access.canRead(null, authentication));
        assertFalse(access.canManageSettings(null, authentication));
        assertFalse(access.canManageTenants(null, authentication));
        assertFalse(access.isOwner(null, authentication));
        verifyNoInteractions(membershipRepositoryMock, creationPermissionRepositoryMock);
    }

    @Test
    void testWhenCallerOwnsDifferentOrganization_thenDenyTargetMembershipRead() {
        var authentication = authenticated(TEST_USER_ID);
        var callerMembership = OrganizationMembership.builder()
                .organizationId(TEST_ORGANIZATION_ID)
                .userId(TEST_USER_ID)
                .role(OrganizationRole.OWNER)
                .build();
        when(membershipRepositoryMock.findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenReturn(Optional.of(callerMembership));
        when(membershipRepositoryMock.findOrganizationIdById(TEST_MEMBERSHIP_ID))
                .thenReturn(Optional.of(OTHER_ORGANIZATION_ID));

        assertTrue(access.isOwner(TEST_ORGANIZATION_ID, authentication));
        assertFalse(access.canReadMembership(TEST_MEMBERSHIP_ID, authentication));
        assertFalse(access.canManageSettings(OTHER_ORGANIZATION_ID, authentication));
        assertFalse(access.canManageTenants(OTHER_ORGANIZATION_ID, authentication));
        assertFalse(access.isOwner(OTHER_ORGANIZATION_ID, authentication));
        verify(membershipRepositoryMock, atLeastOnce())
                .findByOrganizationIdAndUserId(OTHER_ORGANIZATION_ID, TEST_USER_ID);
    }

    @Test
    void testWhenMembershipBelongsToCallerOrganization_thenAllowRead() {
        var membership = OrganizationMembership.builder()
                .organizationId(TEST_ORGANIZATION_ID)
                .userId(TEST_USER_ID)
                .role(OrganizationRole.ADMIN)
                .build();
        when(membershipRepositoryMock.findOrganizationIdById(TEST_MEMBERSHIP_ID))
                .thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        when(membershipRepositoryMock.findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership));

        assertTrue(access.canReadMembership(TEST_MEMBERSHIP_ID, authenticated(TEST_USER_ID)));
    }

    @Test
    void testWhenMembershipMissing_thenDenyRead() {
        assertFalse(access.canReadMembership(TEST_MEMBERSHIP_ID, authenticated(TEST_USER_ID)));

        verify(membershipRepositoryMock).findOrganizationIdById(TEST_MEMBERSHIP_ID);
    }

    @Test
    void testWhenUuidPrincipalAuthenticated_thenReturnCurrentUserWithoutMembership() {
        SecurityContextHolder.getContext().setAuthentication(authenticated(TEST_USER_ID));

        assertEquals(TEST_USER_ID, access.currentUserId());

        verifyNoInteractions(membershipRepositoryMock, creationPermissionRepositoryMock);
    }

    private static Authentication authenticated(Object principal) {
        return new PreAuthenticatedAuthenticationToken(principal, null, List.of());
    }

    private static Stream<Boolean> creationPermissions() {
        return Stream.of(true, false);
    }

    private static Stream<Arguments> invalidAuthentications() {
        return Stream.of(
                Arguments.of((Authentication) null),
                Arguments.of(new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null)),
                Arguments.of(authenticated(STRING_PRINCIPAL)));
    }
}
