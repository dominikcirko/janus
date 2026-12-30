package janus.tenancy.tenant.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.tenancy.TenantRole;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.tenant.application.mapper.TenantMembershipMapper;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.out.TenantRepository;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.tenancy.organization.testdata.OrganizationTestDataFactory.TEST_ORGANIZATION_ID;
import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_MEMBERSHIP_ID;
import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.tenant.testdata.TenantTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TenantMembershipLookupTest {

    private static final String STORAGE_FAILURE_MESSAGE = "Tenancy storage is unavailable";

    @Mock
    private TenantMembershipRepository membershipRepositoryMock;
    @Mock
    private TenantRepository tenantRepositoryMock;
    @Mock
    private OrganizationMembershipRepository organizationMembershipRepositoryMock;
    @Mock
    private OrganizationCreationPermissionRepository creationPermissionRepositoryMock;
    @Mock
    private TenantAccess tenantAccessMock;
    @Mock
    private TenantMembershipMapper mapperMock;

    @Mock
    private MemberAccountDirectory accountsMock;

    private TenantMembershipService service;

    @BeforeEach
    void setUp() {
        service = new TenantMembershipService(membershipRepositoryMock, tenantRepositoryMock,
                organizationMembershipRepositoryMock, creationPermissionRepositoryMock, tenantAccessMock, mapperMock, accountsMock);
    }

    @ParameterizedTest
    @MethodSource("membershipStates")
    void testWhenRoleLookedUp_thenReturnOnlyActiveTenantMembershipRole(
            TenantRole role, TenantMembershipStatus status, Optional<TenantRole> expectedRole) {
        var storedMembership = role == null ? Optional.<TenantMembership>empty() : Optional.of(membership(role, status));
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(storedMembership);

        assertEquals(expectedRole, service.findActiveRole(TEST_TENANT_ID, TEST_USER_ID));

        verify(membershipRepositoryMock).findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID);
        verifyNoMoreInteractions(membershipRepositoryMock);
        verifyNoInteractions(tenantRepositoryMock, organizationMembershipRepositoryMock,
                creationPermissionRepositoryMock, tenantAccessMock, mapperMock, accountsMock);
    }

    @ParameterizedTest
    @MethodSource("authorityStates")
    void testWhenAuthorityLookedUp_thenCombineIndependentTenantOrganizationAndCreationPermissions(
            TenantRole role, TenantMembershipStatus status, OrganizationRole organizationRole, boolean creator,
            Optional<TenantRole> expectedRole, boolean expectedAdministrator) {
        when(tenantRepositoryMock.findOrganizationIdById(TEST_TENANT_ID)).thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        var storedMembership = role == null ? Optional.<TenantMembership>empty() : Optional.of(membership(role, status));
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(storedMembership);
        var organizationMembership = organizationRole == null ? Optional.<OrganizationMembership>empty()
                : Optional.of(OrganizationMembership.builder()
                        .organizationId(TEST_ORGANIZATION_ID)
                        .userId(TEST_USER_ID)
                        .role(organizationRole)
                        .build());
        when(organizationMembershipRepositoryMock.findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenReturn(organizationMembership);
        when(creationPermissionRepositoryMock.existsByUserId(TEST_USER_ID)).thenReturn(creator);

        var authority = service.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID);

        assertEquals(expectedRole, authority.tenantRole());
        assertEquals(expectedAdministrator, authority.organizationAdministrator());
        assertEquals(creator, authority.organizationCreator());
        var lookupOrder = inOrder(tenantRepositoryMock, membershipRepositoryMock,
                organizationMembershipRepositoryMock, creationPermissionRepositoryMock);
        lookupOrder.verify(tenantRepositoryMock).findOrganizationIdById(TEST_TENANT_ID);
        lookupOrder.verify(membershipRepositoryMock).findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID);
        lookupOrder.verify(organizationMembershipRepositoryMock)
                .findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID);
        lookupOrder.verify(creationPermissionRepositoryMock).existsByUserId(TEST_USER_ID);
        lookupOrder.verifyNoMoreInteractions();
        verifyNoInteractions(tenantAccessMock, mapperMock, accountsMock);
    }

    @ParameterizedTest
    @MethodSource("invalidIds")
    void testWhenRoleLookupIdMissing_thenRejectBeforeRepositoryCalls(UUID tenantId, UUID userId) {
        assertThrows(InvalidRequestException.class, () -> service.findActiveRole(tenantId, userId));

        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("invalidIds")
    void testWhenAuthorityLookupIdMissing_thenRejectBeforeRepositoryCalls(UUID tenantId, UUID userId) {
        assertThrows(InvalidRequestException.class, () -> service.getUserAuthority(tenantId, userId));

        assertNoDependenciesCalled();
    }

    @Test
    void testWhenTenantHasNoParentOrganization_thenRejectAuthorityLookupBeforeOtherRepositories() {
        when(tenantRepositoryMock.findOrganizationIdById(TEST_TENANT_ID)).thenReturn(Optional.empty());

        var exception = assertThrows(ResourceNotFoundException.class,
                () -> service.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID));

        assertEquals(HttpStatus.NOT_FOUND, exception.getHttpStatus());
        verifyNoInteractions(membershipRepositoryMock, organizationMembershipRepositoryMock,
                creationPermissionRepositoryMock, tenantAccessMock, mapperMock, accountsMock);
    }

    @Test
    void testWhenRoleRepositoryFails_thenPropagateFailureWithoutOtherLookups() {
        var failure = new DataAccessResourceFailureException(STORAGE_FAILURE_MESSAGE);
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID)).thenThrow(failure);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.findActiveRole(TEST_TENANT_ID, TEST_USER_ID)));

        verifyNoInteractions(tenantRepositoryMock, organizationMembershipRepositoryMock,
                creationPermissionRepositoryMock, tenantAccessMock, mapperMock, accountsMock);
    }

    @Test
    void testWhenParentOrganizationLookupFails_thenPropagateBeforeOtherLookups() {
        var failure = new DataAccessResourceFailureException(STORAGE_FAILURE_MESSAGE);
        when(tenantRepositoryMock.findOrganizationIdById(TEST_TENANT_ID)).thenThrow(failure);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID)));

        verifyNoInteractions(membershipRepositoryMock, organizationMembershipRepositoryMock,
                creationPermissionRepositoryMock, tenantAccessMock, mapperMock, accountsMock);
    }

    @Test
    void testWhenTenantMembershipLookupFails_thenPropagateBeforeOrganizationPermissions() {
        var failure = new DataAccessResourceFailureException(STORAGE_FAILURE_MESSAGE);
        when(tenantRepositoryMock.findOrganizationIdById(TEST_TENANT_ID)).thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID)).thenThrow(failure);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID)));

        verifyNoInteractions(organizationMembershipRepositoryMock, creationPermissionRepositoryMock,
                tenantAccessMock, mapperMock, accountsMock);
    }

    @Test
    void testWhenOrganizationMembershipLookupFails_thenPropagateBeforeCreationPermission() {
        var failure = new DataAccessResourceFailureException(STORAGE_FAILURE_MESSAGE);
        when(tenantRepositoryMock.findOrganizationIdById(TEST_TENANT_ID)).thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        when(organizationMembershipRepositoryMock.findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenThrow(failure);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID)));

        verifyNoInteractions(creationPermissionRepositoryMock, tenantAccessMock, mapperMock, accountsMock);
    }

    @Test
    void testWhenCreationPermissionLookupFails_thenPropagateWithoutPartialAuthority() {
        var failure = new DataAccessResourceFailureException(STORAGE_FAILURE_MESSAGE);
        when(tenantRepositoryMock.findOrganizationIdById(TEST_TENANT_ID)).thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        when(creationPermissionRepositoryMock.existsByUserId(TEST_USER_ID)).thenThrow(failure);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.getUserAuthority(TEST_TENANT_ID, TEST_USER_ID)));

        verifyNoInteractions(tenantAccessMock, mapperMock, accountsMock);
    }

    private static TenantMembership membership(TenantRole role, TenantMembershipStatus status) {
        return TenantMembership.builder()
                .id(TEST_MEMBERSHIP_ID)
                .tenantId(TEST_TENANT_ID)
                .userId(TEST_USER_ID)
                .role(role)
                .status(status)
                .metadata(Map.of())
                .build();
    }

    private void assertNoDependenciesCalled() {
        verifyNoInteractions(membershipRepositoryMock, tenantRepositoryMock, organizationMembershipRepositoryMock,
                creationPermissionRepositoryMock, tenantAccessMock, mapperMock, accountsMock);
    }

    private static Stream<Arguments> invalidIds() {
        return Stream.of(Arguments.of(null, TEST_USER_ID), Arguments.of(TEST_TENANT_ID, null));
    }

    private static Stream<Arguments> membershipStates() {
        return Stream.of(
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, Optional.of(TenantRole.MEMBER)),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE, Optional.of(TenantRole.ADMIN)),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.ACTIVE, Optional.of(TenantRole.OWNER)),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED, Optional.empty()),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED, Optional.empty()),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.SUSPENDED, Optional.empty()),
                Arguments.of(null, null, Optional.empty()));
    }

    private static Stream<Arguments> authorityStates() {
        return Stream.of(
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, null, false,
                        Optional.of(TenantRole.MEMBER), false),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.ACTIVE, null, false,
                        Optional.of(TenantRole.OWNER), false),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE, null, true,
                        Optional.of(TenantRole.ADMIN), false),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, OrganizationRole.ADMIN, false,
                        Optional.of(TenantRole.MEMBER), true),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, OrganizationRole.OWNER, true,
                        Optional.of(TenantRole.MEMBER), true),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.SUSPENDED, OrganizationRole.OWNER, false,
                        Optional.empty(), true),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED, null, true,
                        Optional.empty(), false),
                Arguments.of(null, null, OrganizationRole.ADMIN, false, Optional.empty(), true),
                Arguments.of(null, null, OrganizationRole.OWNER, true, Optional.empty(), true),
                Arguments.of(null, null, null, false, Optional.empty(), false));
    }
}
