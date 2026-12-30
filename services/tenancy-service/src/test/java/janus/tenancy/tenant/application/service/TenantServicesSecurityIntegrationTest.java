package janus.tenancy.tenant.application.service;

import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.security.authorization.JanusApiScope;
import janus.common.security.authorization.exception.InsufficientScopeException;
import janus.common.tenancy.TenantRole;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.out.OrganizationRepository;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.tenant.application.mapper.TenantMapper;
import janus.tenancy.tenant.application.mapper.TenantMembershipMapper;
import janus.tenancy.tenant.application.port.out.TenantIssuerCacheInvalidator;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.out.TenantRepository;
import janus.tenancy.tenant.application.port.usecase.TenantMembershipUseCase;
import janus.tenancy.tenant.application.port.usecase.TenantUseCase;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipCreateInput;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipUpdateInput;
import janus.tenancy.tenant.application.service.testhelper.TenantServicesSecurityTestConfig;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory;
import janus.tenancy.tenant.testdata.TenantTestDataFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.TENANTS_READ;
import static janus.common.security.authorization.JanusApiScope.TENANTS_WRITE;
import static janus.tenancy.organization.testdata.OrganizationTestDataFactory.TEST_ORGANIZATION_ID;
import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_MEMBERSHIP_ID;
import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.tenant.testdata.TenantTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(TenantServicesSecurityTestConfig.class)
public class TenantServicesSecurityIntegrationTest {

    private static final String ACCOUNT_NAME = "Test member";
    private static final String ACCOUNT_EMAIL = "member@example.test";

    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String DELETE_MEMBER = "delete member";
    private static final long LAST_OWNER_COUNT = 1L;

    @MockitoBean
    private MemberAccountDirectory accountsMock;

    @Autowired
    private TenantUseCase tenantService;
    @Autowired
    private TenantMembershipUseCase membershipService;
    @Autowired
    private TenantAccess tenantAccess;

    @MockitoBean
    private TenantRepository tenantRepositoryMock;
    @MockitoBean
    private OrganizationRepository organizationRepositoryMock;
    @MockitoBean
    private OrganizationMembershipRepository organizationMembershipRepositoryMock;
    @MockitoBean
    private OrganizationCreationPermissionRepository creationPermissionRepositoryMock;
    @MockitoBean
    private TenantMembershipRepository membershipRepositoryMock;
    @MockitoBean
    private TenantMapper tenantMapperMock;
    @MockitoBean
    private TenantMembershipMapper membershipMapperMock;
    @MockitoBean
    private TenantIssuerCacheInvalidator issuerCacheInvalidatorMock;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWhenContextStarts_thenUseRealServiceProxies() {
        assertTrue(AopUtils.isAopProxy(tenantService));
        assertTrue(AopUtils.isAopProxy(membershipService));
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenRequiredScopeMissing_thenDenyBeforeOutboundCalls(String name, JanusApiScope scope,
            Consumer<TenantServicesSecurityIntegrationTest> operation) {
        authenticate();

        var exception = assertThrows(InsufficientScopeException.class, () -> operation.accept(this), name);

        assertEquals(scope, exception.getRequiredScope());
        assertNoOutboundCalls();
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenOnlyUnrelatedScopePresent_thenDenyBeforeOutboundCalls(String name, JanusApiScope scope,
            Consumer<TenantServicesSecurityIntegrationTest> operation) {
        authenticate(scope == TENANTS_READ ? TENANTS_WRITE : TENANTS_READ);

        var exception = assertThrows(InsufficientScopeException.class, () -> operation.accept(this), name);

        assertEquals(scope, exception.getRequiredScope());
        assertNoOutboundCalls();
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenAuthenticationMissing_thenDenyBeforeOutboundCalls(String name, JanusApiScope scope,
            Consumer<TenantServicesSecurityIntegrationTest> operation) {
        var exception = assertThrows(RuntimeException.class, () -> operation.accept(this), name);

        assertInstanceOf(AuthenticationCredentialsNotFoundException.class,
                NestedExceptionUtils.getMostSpecificCause(exception));
        assertNoOutboundCalls();
    }

    @ParameterizedTest
    @EnumSource(OrganizationRole.class)
    void testWhenOrganizationAdministratorCreatesTenant_thenPersistInitialActiveOwner(OrganizationRole role) {
        authenticate(TENANTS_WRITE);
        stubOrganizationCaller(role);
        when(organizationRepositoryMock.existsById(TEST_ORGANIZATION_ID)).thenReturn(true);
        var input = TenantTestDataFactory.createValidInput();
        var tenant = TenantTestDataFactory.createActiveTenant();
        var output = TenantTestDataFactory.createActiveOutput();
        when(tenantMapperMock.toTenant(TEST_ORGANIZATION_ID, input)).thenReturn(tenant);
        when(tenantRepositoryMock.save(tenant)).thenReturn(tenant);
        when(tenantMapperMock.toOutput(tenant)).thenReturn(output);

        assertSame(output, tenantService.createTenant(TEST_ORGANIZATION_ID, input));

        var owner = TenantMembership.builder()
                .tenantId(TEST_TENANT_ID)
                .userId(TEST_USER_ID)
                .role(TenantRole.OWNER)
                .status(TenantMembershipStatus.ACTIVE)
                .metadata(Map.of())
                .build();
        verify(membershipRepositoryMock).save(owner);
    }

    @Test
    void testWhenTenantOwnerHasNoOrganizationMembership_thenDenyTenantCreation() {
        authenticate(TENANTS_WRITE);
        stubTenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        assertTrue(tenantAccess.isOwner(TEST_TENANT_ID, SecurityContextHolder.getContext().getAuthentication()));

        var input = TenantTestDataFactory.createValidInput();
        assertThrows(AccessDeniedException.class,
                () -> tenantService.createTenant(TEST_ORGANIZATION_ID, input));

        verifyNoInteractions(tenantRepositoryMock, tenantMapperMock, organizationRepositoryMock);
        verify(membershipRepositoryMock, never()).save(any());
    }

    @ParameterizedTest
    @MethodSource("tenantRolePolicies")
    void testWhenCallerHasTenantRoleAndStatus_thenEnforceReadAndSettingsBoundaries(
            TenantRole role, TenantMembershipStatus status, boolean readable, boolean manageable) {
        authenticate(TENANTS_READ, TENANTS_WRITE);
        stubTenantCaller(role, status);
        var tenant = TenantTestDataFactory.createActiveTenant();
        var input = TenantTestDataFactory.createValidUpdateInput();
        var output = TenantTestDataFactory.createSuspendedOutput();
        when(tenantRepositoryMock.findById(TEST_TENANT_ID)).thenReturn(Optional.of(tenant));
        when(tenantMapperMock.toUpdatedTenant(tenant, input)).thenReturn(tenant);
        when(tenantMapperMock.withUpdatedStatus(tenant, TenantStatus.SUSPENDED)).thenReturn(tenant);
        when(tenantRepositoryMock.save(tenant)).thenReturn(tenant);
        when(tenantMapperMock.toOutput(tenant)).thenReturn(output);

        if (readable) {
            assertSame(output, tenantService.getTenant(TEST_TENANT_ID));
        } else {
            assertThrows(AccessDeniedException.class, () -> tenantService.getTenant(TEST_TENANT_ID));
        }
        if (manageable) {
            assertSame(output, tenantService.updateTenant(TEST_TENANT_ID, input));
            assertSame(output, tenantService.changeTenantStatus(TEST_TENANT_ID, TenantStatus.SUSPENDED));
        } else {
            assertThrows(AccessDeniedException.class, () -> tenantService.updateTenant(TEST_TENANT_ID, input));
            assertThrows(AccessDeniedException.class,
                    () -> tenantService.changeTenantStatus(TEST_TENANT_ID, TenantStatus.SUSPENDED));
            verify(tenantRepositoryMock, never()).save(any());
        }
        if (!readable) {
            verifyNoInteractions(tenantRepositoryMock, tenantMapperMock);
        }
    }

    @ParameterizedTest
    @MethodSource("tenantDeletionPolicies")
    void testWhenCallerDeletesTenant_thenRequireActiveOwner(
            TenantRole role, TenantMembershipStatus status, boolean allowed) {
        authenticate(TENANTS_WRITE);
        stubTenantCaller(role, status);
        when(tenantRepositoryMock.findByIdForUpdate(TEST_TENANT_ID))
                .thenReturn(Optional.of(TenantTestDataFactory.createActiveTenant()));

        if (allowed) {
            tenantService.deleteTenant(TEST_TENANT_ID);
            verify(tenantRepositoryMock).deleteById(TEST_TENANT_ID);
            verify(issuerCacheInvalidatorMock).invalidate(TEST_TENANT_ID);
        } else {
            assertThrows(AccessDeniedException.class, () -> tenantService.deleteTenant(TEST_TENANT_ID));
            verifyNoInteractions(tenantRepositoryMock, issuerCacheInvalidatorMock);
        }
    }

    @Test
    void testWhenCallerOwnsOneTenant_thenDenyOtherTenantSettingsAndDelete() {
        authenticate(TENANTS_WRITE);
        stubTenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        assertTrue(tenantAccess.isOwner(TEST_TENANT_ID, SecurityContextHolder.getContext().getAuthentication()));

        var input = TenantTestDataFactory.createValidUpdateInput();
        assertThrows(AccessDeniedException.class, () -> tenantService.updateTenant(
                OTHER_TENANT_ID, input));
        assertThrows(AccessDeniedException.class, () -> tenantService.deleteTenant(OTHER_TENANT_ID));

        verifyNoInteractions(tenantRepositoryMock, tenantMapperMock, issuerCacheInvalidatorMock);
    }

    @Test
    void testWhenOrganizationAdministratorListsTenants_thenUseParentOrganizationMembership() {
        authenticate(TENANTS_READ);
        stubOrganizationCaller(OrganizationRole.ADMIN);
        var tenant = TenantTestDataFactory.createActiveTenant();
        var output = TenantTestDataFactory.createActiveOutput();
        when(tenantRepositoryMock.findAllByOrganizationId(TEST_ORGANIZATION_ID)).thenReturn(List.of(tenant));
        when(tenantMapperMock.toOutput(tenant)).thenReturn(output);

        assertEquals(List.of(output), tenantService.getTenants(TEST_ORGANIZATION_ID));

        verifyNoInteractions(membershipRepositoryMock);
    }

    @ParameterizedTest
    @MethodSource("membershipReadPolicies")
    void testWhenCallerReadsMembership_thenRequireActiveSelfOrTenantManagement(
            UUID targetUserId, TenantRole callerRole, TenantMembershipStatus targetStatus, boolean allowed) {
        authenticate(TENANTS_READ);
        stubTenantCaller(callerRole, TenantMembershipStatus.ACTIVE);
        var target = membership(targetUserId, TenantRole.MEMBER, targetStatus);
        var output = TenantMembershipTestDataFactory.createActiveOutput();
        when(membershipRepositoryMock.findById(TEST_MEMBERSHIP_ID)).thenReturn(Optional.of(target));
        var account = new MemberAccount(targetUserId, ACCOUNT_NAME, ACCOUNT_EMAIL, null, true);
        when(accountsMock.findAccounts(java.util.Set.of(targetUserId))).thenReturn(Map.of(targetUserId, account));
        when(membershipMapperMock.toOutput(target, account)).thenReturn(output);

        if (allowed) {
            assertSame(output, membershipService.getTenantMembership(TEST_MEMBERSHIP_ID));
        } else {
            assertThrows(AccessDeniedException.class,
                    () -> membershipService.getTenantMembership(TEST_MEMBERSHIP_ID));
            verifyNoInteractions(membershipMapperMock);
        }
    }

    @ParameterizedTest
    @EnumSource(TenantRole.class)
    void testWhenCallerListsMemberships_thenRequireMemberManagement(TenantRole role) {
        authenticate(TENANTS_READ);
        stubTenantCaller(role, TenantMembershipStatus.ACTIVE);
        when(membershipRepositoryMock.findAllByTenantId(TEST_TENANT_ID)).thenReturn(List.of());

        if (role == TenantRole.MEMBER) {
            assertThrows(AccessDeniedException.class, () -> membershipService.getTenantMemberships(TEST_TENANT_ID, null));
            verify(membershipRepositoryMock, never()).findAllByTenantId(any());
        } else {
            assertTrue(membershipService.getTenantMemberships(TEST_TENANT_ID, null).isEmpty());
            verify(membershipRepositoryMock).findAllByTenantId(TEST_TENANT_ID);
        }
    }

    @ParameterizedTest
    @MethodSource("administratorMembershipMutations")
    void testWhenAdministratorChangesMembership_thenRestrictWritesToOrdinaryMembers(String name,
            TenantRole targetRole, boolean allowed, Consumer<TenantServicesSecurityIntegrationTest> operation) {
        authenticate(TENANTS_WRITE);
        stubTenantCaller(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE);
        var target = membership(OTHER_USER_ID, targetRole, TenantMembershipStatus.ACTIVE);
        stubMembershipMutation(target);

        if (allowed) {
            operation.accept(this);
            if (name.equals(DELETE_MEMBER)) {
                verify(membershipRepositoryMock).deleteById(TEST_MEMBERSHIP_ID);
            } else {
                verify(membershipRepositoryMock).save(target);
            }
        } else {
            assertThrows(ForbiddenException.class, () -> operation.accept(this), name);
            verify(membershipRepositoryMock, never()).save(any());
            verify(membershipRepositoryMock, never()).deleteById(any());
            verifyNoInteractions(membershipMapperMock);
        }
        verify(tenantRepositoryMock).findByIdForUpdate(TEST_TENANT_ID);
    }

    @Test
    void testWhenOwnerPromotesMember_thenAllowPrivilegedMembershipChange() {
        authenticate(TENANTS_WRITE);
        stubTenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        var target = membership(OTHER_USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE);
        stubMembershipMutation(target);

        membershipService.updateTenantMembership(TEST_MEMBERSHIP_ID,
                new TenantMembershipUpdateInput(TenantRole.OWNER, Map.of()));

        verify(membershipRepositoryMock).save(target);
    }

    @ParameterizedTest
    @MethodSource("lastOwnerMutations")
    void testWhenLastActiveOwnerWouldBeRemoved_thenRejectDespiteScopeAndOwnership(String name,
            Consumer<TenantServicesSecurityIntegrationTest> operation) {
        authenticate(TENANTS_WRITE);
        stubTenantCaller(TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        stubMembershipMutation(membership(TEST_USER_ID, TenantRole.OWNER, TenantMembershipStatus.ACTIVE));
        when(membershipRepositoryMock.countByTenantIdAndRoleAndStatus(
                TEST_TENANT_ID, TenantRole.OWNER, TenantMembershipStatus.ACTIVE)).thenReturn(LAST_OWNER_COUNT);

        assertThrows(ForbiddenException.class, () -> operation.accept(this), name);

        verify(membershipRepositoryMock, never()).save(any());
        verify(membershipRepositoryMock, never()).deleteById(any());
        verifyNoInteractions(membershipMapperMock);
    }

    private void authenticate(JanusApiScope... scopes) {
        var authorities = Arrays.stream(scopes)
                .map(scope -> new SimpleGrantedAuthority(SCOPE_PREFIX + scope.value()))
                .toList();
        SecurityContextHolder.getContext().setAuthentication(
                new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null, authorities));
    }

    private void stubOrganizationCaller(OrganizationRole role) {
        var membership = OrganizationMembership.builder()
                .organizationId(TEST_ORGANIZATION_ID)
                .userId(TEST_USER_ID)
                .role(role)
                .build();
        when(organizationMembershipRepositoryMock.findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership));
    }

    private void stubTenantCaller(TenantRole role, TenantMembershipStatus status) {
        when(membershipRepositoryMock.findByTenantIdAndUserId(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(membership(TEST_USER_ID, role, status)));
    }

    private static TenantMembership membership(UUID userId, TenantRole role, TenantMembershipStatus status) {
        return TenantMembership.builder()
                .id(TEST_MEMBERSHIP_ID)
                .tenantId(TEST_TENANT_ID)
                .userId(userId)
                .role(role)
                .status(status)
                .metadata(Map.of())
                .build();
    }

    private void stubMembershipMutation(TenantMembership target) {
        var account = new MemberAccount(target.getUserId(), ACCOUNT_NAME, ACCOUNT_EMAIL, null, true);
        when(accountsMock.findAccounts(java.util.Set.of(target.getUserId())))
                .thenReturn(Map.of(target.getUserId(), account));
        when(tenantRepositoryMock.findOrganizationIdById(TEST_TENANT_ID))
                .thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        when(organizationMembershipRepositoryMock.existsByOrganizationIdAndUserId(
                TEST_ORGANIZATION_ID, target.getUserId())).thenReturn(true);
        when(tenantRepositoryMock.findByIdForUpdate(TEST_TENANT_ID))
                .thenReturn(Optional.of(TenantTestDataFactory.createActiveTenant()));
        when(membershipRepositoryMock.findTenantIdById(TEST_MEMBERSHIP_ID)).thenReturn(Optional.of(TEST_TENANT_ID));
        when(membershipRepositoryMock.findById(TEST_MEMBERSHIP_ID)).thenReturn(Optional.of(target));
        when(membershipMapperMock.toTenantMembership(any(), any())).thenReturn(target);
        when(membershipMapperMock.toUpdatedTenantMembership(any(), any())).thenReturn(target);
        when(membershipMapperMock.withUpdatedStatus(any(), any())).thenReturn(target);
        when(membershipRepositoryMock.save(target)).thenReturn(target);
    }

    private void assertNoOutboundCalls() {
        verifyNoInteractions(tenantRepositoryMock, organizationRepositoryMock, organizationMembershipRepositoryMock,
                creationPermissionRepositoryMock, membershipRepositoryMock, tenantMapperMock,
                membershipMapperMock, issuerCacheInvalidatorMock);
    }

    private static Stream<Arguments> tenantRolePolicies() {
        return Stream.of(
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.ACTIVE, true, true),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE, true, true),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, true, false),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.SUSPENDED, false, false),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED, false, false),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED, false, false));
    }

    private static Stream<Arguments> tenantDeletionPolicies() {
        return Stream.of(
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.ACTIVE, true),
                Arguments.of(TenantRole.ADMIN, TenantMembershipStatus.ACTIVE, false),
                Arguments.of(TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, false),
                Arguments.of(TenantRole.OWNER, TenantMembershipStatus.SUSPENDED, false));
    }

    private static Stream<Arguments> membershipReadPolicies() {
        return Stream.of(
                Arguments.of(TEST_USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, true),
                Arguments.of(TEST_USER_ID, TenantRole.MEMBER, TenantMembershipStatus.SUSPENDED, false),
                Arguments.of(OTHER_USER_ID, TenantRole.MEMBER, TenantMembershipStatus.ACTIVE, false),
                Arguments.of(OTHER_USER_ID, TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED, true));
    }

    private static Stream<Arguments> administratorMembershipMutations() {
        return Stream.of(
                mutation("create member", TenantRole.MEMBER, true, test -> test.membershipService.createTenantMembership(
                        TEST_TENANT_ID, new TenantMembershipCreateInput(OTHER_USER_ID, TenantRole.MEMBER, Map.of()))),
                mutation("create admin", TenantRole.ADMIN, false, test -> test.membershipService.createTenantMembership(
                        TEST_TENANT_ID, new TenantMembershipCreateInput(OTHER_USER_ID, TenantRole.ADMIN, Map.of()))),
                mutation("create owner", TenantRole.OWNER, false, test -> test.membershipService.createTenantMembership(
                        TEST_TENANT_ID, new TenantMembershipCreateInput(OTHER_USER_ID, TenantRole.OWNER, Map.of()))),
                mutation("update member", TenantRole.MEMBER, true, test -> test.membershipService.updateTenantMembership(
                        TEST_MEMBERSHIP_ID, new TenantMembershipUpdateInput(TenantRole.MEMBER, Map.of()))),
                mutation("promote member", TenantRole.MEMBER, false, test -> test.membershipService.updateTenantMembership(
                        TEST_MEMBERSHIP_ID, new TenantMembershipUpdateInput(TenantRole.ADMIN, Map.of()))),
                mutation("demote admin", TenantRole.ADMIN, false, test -> test.membershipService.updateTenantMembership(
                        TEST_MEMBERSHIP_ID, new TenantMembershipUpdateInput(TenantRole.MEMBER, Map.of()))),
                mutation("demote owner", TenantRole.OWNER, false, test -> test.membershipService.updateTenantMembership(
                        TEST_MEMBERSHIP_ID, new TenantMembershipUpdateInput(TenantRole.MEMBER, Map.of()))),
                mutation("suspend member", TenantRole.MEMBER, true, test -> test.membershipService.changeTenantMembershipStatus(
                        TEST_MEMBERSHIP_ID, TenantMembershipStatus.SUSPENDED)),
                mutation("suspend admin", TenantRole.ADMIN, false, test -> test.membershipService.changeTenantMembershipStatus(
                        TEST_MEMBERSHIP_ID, TenantMembershipStatus.SUSPENDED)),
                mutation("suspend owner", TenantRole.OWNER, false, test -> test.membershipService.changeTenantMembershipStatus(
                        TEST_MEMBERSHIP_ID, TenantMembershipStatus.SUSPENDED)),
                mutation(DELETE_MEMBER, TenantRole.MEMBER, true,
                        test -> test.membershipService.deleteTenantMembership(TEST_MEMBERSHIP_ID)),
                mutation("delete admin", TenantRole.ADMIN, false,
                        test -> test.membershipService.deleteTenantMembership(TEST_MEMBERSHIP_ID)),
                mutation("delete owner", TenantRole.OWNER, false,
                        test -> test.membershipService.deleteTenantMembership(TEST_MEMBERSHIP_ID)));
    }

    private static Stream<Arguments> lastOwnerMutations() {
        return Stream.of(
                ownerMutation("demote last owner", test -> test.membershipService.updateTenantMembership(
                        TEST_MEMBERSHIP_ID, new TenantMembershipUpdateInput(TenantRole.MEMBER, Map.of()))),
                ownerMutation("suspend last owner", test -> test.membershipService.changeTenantMembershipStatus(
                        TEST_MEMBERSHIP_ID, TenantMembershipStatus.SUSPENDED)),
                ownerMutation("delete last owner", test -> test.membershipService.deleteTenantMembership(TEST_MEMBERSHIP_ID)));
    }

    private static Stream<Arguments> protectedOperations() {
        return Stream.of(
                operation("create tenant", TENANTS_WRITE, test -> test.tenantService.createTenant(
                        TEST_ORGANIZATION_ID, TenantTestDataFactory.createValidInput())),
                operation("read tenant", TENANTS_READ, test -> test.tenantService.getTenant(TEST_TENANT_ID)),
                operation("list tenants", TENANTS_READ, test -> test.tenantService.getTenants(TEST_ORGANIZATION_ID)),
                operation("update tenant", TENANTS_WRITE, test -> test.tenantService.updateTenant(
                        TEST_TENANT_ID, TenantTestDataFactory.createValidUpdateInput())),
                operation("change tenant status", TENANTS_WRITE,
                        test -> test.tenantService.changeTenantStatus(TEST_TENANT_ID, TenantStatus.SUSPENDED)),
                operation("delete tenant", TENANTS_WRITE, test -> test.tenantService.deleteTenant(TEST_TENANT_ID)),
                operation("create tenant membership", TENANTS_WRITE, test -> test.membershipService.createTenantMembership(
                        TEST_TENANT_ID, TenantMembershipTestDataFactory.createValidInput())),
                operation("read tenant membership", TENANTS_READ,
                        test -> test.membershipService.getTenantMembership(TEST_MEMBERSHIP_ID)),
                operation("list tenant memberships", TENANTS_READ,
                        test -> test.membershipService.getTenantMemberships(TEST_TENANT_ID, null)),
                operation("update tenant membership", TENANTS_WRITE, test -> test.membershipService.updateTenantMembership(
                        TEST_MEMBERSHIP_ID, TenantMembershipTestDataFactory.createValidUpdateInput())),
                operation("change tenant membership status", TENANTS_WRITE,
                        test -> test.membershipService.changeTenantMembershipStatus(TEST_MEMBERSHIP_ID, TenantMembershipStatus.SUSPENDED)),
                operation("delete tenant membership", TENANTS_WRITE,
                        test -> test.membershipService.deleteTenantMembership(TEST_MEMBERSHIP_ID)));
    }

    private static Arguments mutation(String name, TenantRole targetRole, boolean allowed,
            Consumer<TenantServicesSecurityIntegrationTest> operation) {
        return Arguments.of(name, targetRole, allowed, operation);
    }

    private static Arguments ownerMutation(String name, Consumer<TenantServicesSecurityIntegrationTest> operation) {
        return Arguments.of(name, operation);
    }

    private static Arguments operation(String name, JanusApiScope scope,
            Consumer<TenantServicesSecurityIntegrationTest> operation) {
        return Arguments.of(name, scope, operation);
    }
}
