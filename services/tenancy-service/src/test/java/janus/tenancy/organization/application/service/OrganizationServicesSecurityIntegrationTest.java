package janus.tenancy.organization.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.common.security.authorization.JanusApiScope;
import janus.common.security.authorization.exception.InsufficientScopeException;
import janus.tenancy.organization.application.mapper.OrganizationMapper;
import janus.tenancy.organization.application.mapper.OrganizationMembershipMapper;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.out.OrganizationRepository;
import janus.tenancy.organization.application.port.usecase.OrganizationMembershipUseCase;
import janus.tenancy.organization.application.port.usecase.OrganizationUseCase;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.application.service.testhelper.OrganizationServicesSecurityTestConfig;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory;
import janus.tenancy.organization.testdata.OrganizationTestDataFactory;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_CREATE;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_READ;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_WRITE;
import static janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory.TEST_ACCOUNT;
import static janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory.TEST_MEMBERSHIP_ID;
import static janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.organization.testdata.OrganizationTestDataFactory.TEST_ORGANIZATION_ID;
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

@SpringJUnitConfig(OrganizationServicesSecurityTestConfig.class)
public class OrganizationServicesSecurityIntegrationTest {

    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_ORGANIZATION_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String ACCOUNT_EMAIL = "member@example.test";

    @Autowired
    private OrganizationUseCase organizationService;
    @Autowired
    private OrganizationMembershipUseCase membershipService;
    @Autowired
    private OrganizationAccess organizationAccess;

    @MockitoBean
    private OrganizationRepository organizationRepositoryMock;
    @MockitoBean
    private OrganizationMembershipRepository membershipRepositoryMock;
    @MockitoBean
    private OrganizationCreationPermissionRepository creationPermissionRepositoryMock;
    @MockitoBean
    private OrganizationMapper organizationMapperMock;
    @MockitoBean
    private OrganizationMembershipMapper membershipMapperMock;
    @MockitoBean
    private MemberAccountDirectory accountsMock;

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
        assertTrue(AopUtils.isAopProxy(organizationService));
        assertTrue(AopUtils.isAopProxy(membershipService));
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenRequiredScopeMissing_thenDenyBeforeOutboundCalls(String name, JanusApiScope scope,
            Consumer<OrganizationServicesSecurityIntegrationTest> operation) {
        authenticate();

        var exception = assertThrows(InsufficientScopeException.class, () -> operation.accept(this), name);

        assertEquals(scope, exception.getRequiredScope());
        assertNoOutboundCalls();
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenOnlyUnrelatedScopePresent_thenDenyBeforeOutboundCalls(String name, JanusApiScope scope,
            Consumer<OrganizationServicesSecurityIntegrationTest> operation) {
        authenticate(scope == ORGANIZATIONS_READ ? ORGANIZATIONS_WRITE : ORGANIZATIONS_READ);

        var exception = assertThrows(InsufficientScopeException.class, () -> operation.accept(this), name);

        assertEquals(scope, exception.getRequiredScope());
        assertNoOutboundCalls();
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenAuthenticationMissing_thenDenyBeforeOutboundCalls(String name, JanusApiScope scope,
            Consumer<OrganizationServicesSecurityIntegrationTest> operation) {
        var exception = assertThrows(RuntimeException.class, () -> operation.accept(this), name);

        assertInstanceOf(AuthenticationCredentialsNotFoundException.class,
                NestedExceptionUtils.getMostSpecificCause(exception));
        assertNoOutboundCalls();
    }

    @Test
    void testWhenCreationGrantedForAuthenticatedCreator_thenPersistOrganizationAndInitialOwner() {
        authenticate(ORGANIZATIONS_CREATE);
        when(creationPermissionRepositoryMock.existsByUserId(TEST_USER_ID)).thenReturn(true);
        var input = OrganizationTestDataFactory.createValidInput();
        var organization = OrganizationTestDataFactory.createActiveOrganization();
        var output = OrganizationTestDataFactory.createActiveOutput();
        when(organizationMapperMock.toOrganization(input)).thenReturn(organization);
        when(organizationRepositoryMock.save(organization)).thenReturn(organization);
        when(organizationMapperMock.toOutput(organization)).thenReturn(output);

        assertSame(output, organizationService.createOrganization(input, TEST_USER_ID));

        var owner = OrganizationMembership.builder()
                .organizationId(TEST_ORGANIZATION_ID)
                .userId(TEST_USER_ID)
                .role(OrganizationRole.OWNER)
                .build();
        verify(membershipRepositoryMock).save(owner);
    }

    @ParameterizedTest
    @MethodSource("invalidCreators")
    void testWhenCreatorDoesNotMatchPrincipal_thenDenyBeforeCheckingCreationGrant(UUID creatorId) {
        authenticate(ORGANIZATIONS_CREATE);

        var input = OrganizationTestDataFactory.createValidInput();
        assertThrows(AccessDeniedException.class,
                () -> organizationService.createOrganization(input, creatorId));

        assertNoOutboundCalls();
    }

    @Test
    void testWhenCreationGrantMissing_thenDenyDespiteScope() {
        authenticate(ORGANIZATIONS_CREATE);

        var input = OrganizationTestDataFactory.createValidInput();
        assertThrows(AccessDeniedException.class, () -> organizationService.createOrganization(
                input, TEST_USER_ID));

        verify(creationPermissionRepositoryMock).existsByUserId(TEST_USER_ID);
        verifyNoInteractions(organizationRepositoryMock, membershipRepositoryMock,
                organizationMapperMock, membershipMapperMock);
    }

    @ParameterizedTest
    @EnumSource(OrganizationRole.class)
    void testWhenOrganizationAdministratorHasReadScope_thenReadOrganizationAndMembership(OrganizationRole role) {
        authenticate(ORGANIZATIONS_READ);
        stubCaller(role);
        var organization = OrganizationTestDataFactory.createActiveOrganization();
        var output = OrganizationTestDataFactory.createActiveOutput();
        var membership = OrganizationMembershipTestDataFactory.createMembership();
        var membershipOutput = OrganizationMembershipTestDataFactory.createOutput();
        when(organizationRepositoryMock.findById(TEST_ORGANIZATION_ID)).thenReturn(Optional.of(organization));
        when(organizationMapperMock.toOutput(organization)).thenReturn(output);
        when(membershipRepositoryMock.findOrganizationIdById(TEST_MEMBERSHIP_ID))
                .thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        when(membershipRepositoryMock.findById(TEST_MEMBERSHIP_ID)).thenReturn(Optional.of(membership));
        when(accountsMock.findAccounts(Set.of(TEST_USER_ID))).thenReturn(Map.of(TEST_USER_ID, TEST_ACCOUNT));
        when(membershipMapperMock.toOutput(membership, TEST_ACCOUNT)).thenReturn(membershipOutput);

        assertSame(output, organizationService.getOrganization(TEST_ORGANIZATION_ID));
        assertSame(membershipOutput, membershipService.getOrganizationMembership(TEST_MEMBERSHIP_ID));
    }

    @ParameterizedTest
    @EnumSource(OrganizationRole.class)
    void testWhenOrganizationAdministratorHasWriteScope_thenAllowSettingsAndStatus(OrganizationRole role) {
        authenticate(ORGANIZATIONS_WRITE);
        stubCaller(role);
        var organization = OrganizationTestDataFactory.createActiveOrganization();
        var input = OrganizationTestDataFactory.createUpdatedInput();
        var output = OrganizationTestDataFactory.createSuspendedOutput();
        when(organizationRepositoryMock.findById(TEST_ORGANIZATION_ID)).thenReturn(Optional.of(organization));
        when(organizationMapperMock.toUpdatedOrganization(organization, input)).thenReturn(organization);
        when(organizationMapperMock.withUpdatedStatus(organization, OrganizationStatus.SUSPENDED))
                .thenReturn(organization);
        when(organizationRepositoryMock.save(organization)).thenReturn(organization);
        when(organizationMapperMock.toOutput(organization)).thenReturn(output);

        assertSame(output, organizationService.updateOrganization(TEST_ORGANIZATION_ID, input));
        assertSame(output, organizationService.changeOrganizationStatus(TEST_ORGANIZATION_ID,
                OrganizationStatus.SUSPENDED));
    }

    @Test
    void testWhenCallerOwnsOneOrganization_thenDenyOtherOrganizationSettings() {
        authenticate(ORGANIZATIONS_WRITE);
        stubCaller(OrganizationRole.OWNER);
        assertTrue(organizationAccess.isOwner(TEST_ORGANIZATION_ID,
                SecurityContextHolder.getContext().getAuthentication()));

        var input = OrganizationTestDataFactory.createUpdatedInput();
        assertThrows(AccessDeniedException.class, () -> organizationService.updateOrganization(
                OTHER_ORGANIZATION_ID, input));

        verifyNoInteractions(organizationRepositoryMock, organizationMapperMock);
    }

    @Test
    void testWhenAdministratorDeletesOrganization_thenDenyBeforeRepositoryMutation() {
        authenticate(ORGANIZATIONS_WRITE);
        stubCaller(OrganizationRole.ADMIN);

        assertThrows(AccessDeniedException.class, () -> organizationService.deleteOrganization(TEST_ORGANIZATION_ID));

        verifyNoInteractions(organizationRepositoryMock, organizationMapperMock);
    }

    @Test
    void testWhenOwnershipRevokedAfterPreauthorization_thenDenyDeleteAfterLock() {
        authenticate(ORGANIZATIONS_WRITE);
        var owner = callerMembership(OrganizationRole.OWNER);
        when(membershipRepositoryMock.findByOrganizationIdAndUserId(TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenReturn(Optional.of(owner))
                .thenReturn(Optional.empty());
        when(organizationRepositoryMock.findByIdForUpdate(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(OrganizationTestDataFactory.createActiveOrganization()));

        assertThrows(ForbiddenException.class, () -> organizationService.deleteOrganization(TEST_ORGANIZATION_ID));

        verify(organizationRepositoryMock).findByIdForUpdate(TEST_ORGANIZATION_ID);
        verify(organizationRepositoryMock, never()).deleteById(any());
    }

    @ParameterizedTest
    @MethodSource("membershipMutations")
    void testWhenOrganizationAdministratorMutatesMembership_thenOwnerGuardPreventsWrites(
            String name, Consumer<OrganizationServicesSecurityIntegrationTest> operation) {
        authenticate(ORGANIZATIONS_WRITE);
        stubCaller(OrganizationRole.ADMIN);
        when(membershipRepositoryMock.findOrganizationIdById(TEST_MEMBERSHIP_ID))
                .thenReturn(Optional.of(TEST_ORGANIZATION_ID));
        when(organizationRepositoryMock.findByIdForUpdate(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(OrganizationTestDataFactory.createActiveOrganization()));

        assertThrows(ForbiddenException.class, () -> operation.accept(this), name);

        verify(organizationRepositoryMock).findByIdForUpdate(TEST_ORGANIZATION_ID);
        verify(membershipRepositoryMock, never()).save(any());
        verify(membershipRepositoryMock, never()).deleteById(any());
        verifyNoInteractions(membershipMapperMock);
    }

    @Test
    void testWhenOwnerCreatesOrganizationMembership_thenAllowWriteAfterOwnerGuard() {
        authenticate(ORGANIZATIONS_WRITE);
        stubCaller(OrganizationRole.OWNER);
        when(organizationRepositoryMock.findByIdForUpdate(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(OrganizationTestDataFactory.createActiveOrganization()));
        var input = OrganizationMembershipTestDataFactory.createInputWithUserId(OTHER_USER_ID);
        var account = new MemberAccount(input.userId(), null, ACCOUNT_EMAIL, null, true);
        when(accountsMock.findAccounts(Set.of(input.userId())))
                .thenReturn(Map.of(input.userId(), account));
        var membership = OrganizationMembershipTestDataFactory.createMembership();
        var output = OrganizationMembershipTestDataFactory.createOutput();
        when(membershipMapperMock.toOrganizationMembership(TEST_ORGANIZATION_ID, input)).thenReturn(membership);
        when(membershipRepositoryMock.save(membership)).thenReturn(membership);
        when(membershipMapperMock.toOutput(membership, account)).thenReturn(output);

        assertSame(output, membershipService.createOrganizationMembership(TEST_ORGANIZATION_ID, input));

        verify(membershipRepositoryMock).save(membership);
    }

    @Test
    void testWhenCallerListsOrganizations_thenQueryOnlyAuthenticatedMember() {
        authenticate(ORGANIZATIONS_READ);
        when(organizationRepositoryMock.findAllByMemberUserId(TEST_USER_ID)).thenReturn(List.of());

        assertTrue(organizationService.getOrganizations().isEmpty());

        verify(organizationRepositoryMock).findAllByMemberUserId(TEST_USER_ID);
        verifyNoInteractions(membershipRepositoryMock, creationPermissionRepositoryMock);
    }

    private void authenticate(JanusApiScope... scopes) {
        var authorities = Arrays.stream(scopes)
                .map(scope -> new SimpleGrantedAuthority(SCOPE_PREFIX + scope.value()))
                .toList();
        SecurityContextHolder.getContext().setAuthentication(
                new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null, authorities));
    }

    private void stubCaller(OrganizationRole role) {
        when(membershipRepositoryMock.findByOrganizationIdAndUserId(OrganizationTestDataFactory.TEST_ORGANIZATION_ID, TEST_USER_ID))
                .thenReturn(Optional.of(callerMembership(role)));
    }

    private OrganizationMembership callerMembership(OrganizationRole role) {
        return OrganizationMembership.builder()
                .organizationId(OrganizationTestDataFactory.TEST_ORGANIZATION_ID)
                .userId(TEST_USER_ID)
                .role(role)
                .build();
    }

    private void assertNoOutboundCalls() {
        verifyNoInteractions(organizationRepositoryMock, membershipRepositoryMock,
                creationPermissionRepositoryMock, organizationMapperMock, membershipMapperMock, accountsMock);
    }

    private static Stream<UUID> invalidCreators() {
        return Stream.of(null, OTHER_USER_ID);
    }

    private static Stream<Arguments> membershipMutations() {
        return Stream.of(
                mutation("create membership", test -> test.membershipService.createOrganizationMembership(
                        TEST_ORGANIZATION_ID, OrganizationMembershipTestDataFactory.createValidInput())),
                mutation("update membership", test -> test.membershipService.updateOrganizationMembership(
                        TEST_MEMBERSHIP_ID, OrganizationMembershipTestDataFactory.createValidUpdateInput())),
                mutation("delete membership", test -> test.membershipService.deleteOrganizationMembership(TEST_MEMBERSHIP_ID)));
    }

    private static Stream<Arguments> protectedOperations() {
        return Stream.of(
                operation("create organization", ORGANIZATIONS_CREATE, test -> test.organizationService.createOrganization(
                        OrganizationTestDataFactory.createValidInput(), TEST_USER_ID)),
                operation("read organization", ORGANIZATIONS_READ,
                        test -> test.organizationService.getOrganization(TEST_ORGANIZATION_ID)),
                operation("list organizations", ORGANIZATIONS_READ, test -> test.organizationService.getOrganizations()),
                operation("update organization", ORGANIZATIONS_WRITE, test -> test.organizationService.updateOrganization(
                        TEST_ORGANIZATION_ID, OrganizationTestDataFactory.createUpdatedInput())),
                operation("change organization status", ORGANIZATIONS_WRITE,
                        test -> test.organizationService.changeOrganizationStatus(TEST_ORGANIZATION_ID, OrganizationStatus.SUSPENDED)),
                operation("delete organization", ORGANIZATIONS_WRITE,
                        test -> test.organizationService.deleteOrganization(TEST_ORGANIZATION_ID)),
                operation("create organization membership", ORGANIZATIONS_WRITE,
                        test -> test.membershipService.createOrganizationMembership(
                                TEST_ORGANIZATION_ID, OrganizationMembershipTestDataFactory.createValidInput())),
                operation("read organization membership", ORGANIZATIONS_READ,
                        test -> test.membershipService.getOrganizationMembership(TEST_MEMBERSHIP_ID)),
                operation("list organization memberships", ORGANIZATIONS_READ,
                        test -> test.membershipService.getOrganizationMemberships(TEST_ORGANIZATION_ID, null)),
                operation("update organization membership", ORGANIZATIONS_WRITE,
                        test -> test.membershipService.updateOrganizationMembership(
                                TEST_MEMBERSHIP_ID, OrganizationMembershipTestDataFactory.createValidUpdateInput())),
                operation("delete organization membership", ORGANIZATIONS_WRITE,
                        test -> test.membershipService.deleteOrganizationMembership(TEST_MEMBERSHIP_ID)));
    }

    private static Arguments mutation(String name, Consumer<OrganizationServicesSecurityIntegrationTest> operation) {
        return Arguments.of(name, operation);
    }

    private static Arguments operation(String name, JanusApiScope scope,
            Consumer<OrganizationServicesSecurityIntegrationTest> operation) {
        return Arguments.of(name, scope, operation);
    }
}
