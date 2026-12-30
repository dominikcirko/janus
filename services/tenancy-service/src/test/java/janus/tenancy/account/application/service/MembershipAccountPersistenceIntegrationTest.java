package janus.tenancy.account.application.service;

import janus.common.exceptionhandler.JanusBaseException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ServiceUnavailableException;
import janus.common.security.authorization.JanusApiScope;
import janus.common.tenancy.TenantRole;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationMembershipRepository;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationRepository;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationEntity;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationMembershipEntity;
import janus.tenancy.organization.application.port.usecase.OrganizationMembershipUseCase;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembershipCreateInput;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembershipUpdateInput;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantMembershipRepository;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantRepository;
import janus.tenancy.tenant.adapter.out.persistence.entity.TenantEntity;
import janus.tenancy.tenant.adapter.out.persistence.entity.TenantMembershipEntity;
import janus.tenancy.tenant.application.port.usecase.TenantMembershipUseCase;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipCreateInput;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipUpdateInput;
import janus.tenancy.tenant.domain.type.TenantEnvironment;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import janus.tenancy.testhelper.MembershipAccountPersistenceTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_READ;
import static janus.common.security.authorization.JanusApiScope.ORGANIZATIONS_WRITE;
import static janus.common.security.authorization.JanusApiScope.TENANTS_READ;
import static janus.common.security.authorization.JanusApiScope.TENANTS_WRITE;
import static janus.tenancy.testdata.MembershipAccountTestData.ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.CALLER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.EMAIL;
import static janus.tenancy.testdata.MembershipAccountTestData.FAILURE_MESSAGE;
import static janus.tenancy.testdata.MembershipAccountTestData.INACTIVE_ACCOUNT;
import static janus.tenancy.testdata.MembershipAccountTestData.METADATA;
import static janus.tenancy.testdata.MembershipAccountTestData.NAME;
import static janus.tenancy.testdata.MembershipAccountTestData.OTHER_USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.PICTURE;
import static janus.tenancy.testdata.MembershipAccountTestData.QUERY;
import static janus.tenancy.testdata.MembershipAccountTestData.STRIPPED_QUERY;
import static janus.tenancy.testdata.MembershipAccountTestData.SUSPENDED_USER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.UPDATED_METADATA;
import static janus.tenancy.testdata.MembershipAccountTestData.USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@DataJpaTest(useDefaultFilters = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(MembershipAccountPersistenceTestConfig.class)
public class MembershipAccountPersistenceIntegrationTest {

    private static final String ORGANIZATION_NAME = "Membership account organization";
    private static final String TENANT_NAME = "Membership account tenant";
    private static final String SLUG_PREFIX = "member-account-";
    private static final String ISSUER_PREFIX = "https://janus.example.test/member-account/";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final List<Boolean> ACCOUNT_PRESENT = List.of(true, false);

    @Autowired
    private OrganizationMembershipUseCase organizationService;
    @Autowired
    private TenantMembershipUseCase tenantService;
    @Autowired
    private JpaOrganizationRepository organizations;
    @Autowired
    private JpaOrganizationMembershipRepository organizationMembers;
    @Autowired
    private JpaTenantRepository tenants;
    @Autowired
    private JpaTenantMembershipRepository tenantMembers;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private MemberAccountDirectory accounts;

    private UUID organizationId;
    private UUID tenantId;

    @BeforeEach
    void setUp() {
        var scopes = List.of(ORGANIZATIONS_READ, ORGANIZATIONS_WRITE, TENANTS_READ, TENANTS_WRITE);
        var authorities = scopes.stream().map(JanusApiScope::value).map(scope -> new SimpleGrantedAuthority(SCOPE_PREFIX + scope)).toList();
        SecurityContextHolder.getContext().setAuthentication(new PreAuthenticatedAuthenticationToken(CALLER_ID, null, authorities));
        inTransaction(() -> {
            var organization = organizations.save(OrganizationEntity.builder().name(ORGANIZATION_NAME)
                    .slug(SLUG_PREFIX + UUID.randomUUID()).status(OrganizationStatus.ACTIVE).build());
            organizationId = organization.getId();
            var tenant = tenants.save(TenantEntity.builder().organization(organization).name(TENANT_NAME)
                    .slug(SLUG_PREFIX + UUID.randomUUID()).issuer(ISSUER_PREFIX + UUID.randomUUID())
                    .environment(TenantEnvironment.DEVELOPMENT).status(TenantStatus.ACTIVE).build());
            tenantId = tenant.getId();
            organizationMembers.save(OrganizationMembershipEntity.builder().organization(organization).userId(CALLER_ID)
                    .role(OrganizationRole.OWNER).build());
            tenantMembers.save(TenantMembershipEntity.builder().tenant(tenant).userId(CALLER_ID).role(TenantRole.OWNER)
                    .status(TenantMembershipStatus.ACTIVE).metadata(Map.of()).build());
            return null;
        });
    }

    @AfterEach
    void releaseAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWhenActiveAccountAddedToOrganizationThenTenant_thenCommitMembershipsWithProfileAndMetadata() {
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT));

        var organizationResult = organizationService.createOrganizationMembership(organizationId,
                new OrganizationMembershipCreateInput(USER_ID, OrganizationRole.ADMIN));
        var tenantResult = tenantService.createTenantMembership(tenantId,
                new TenantMembershipCreateInput(USER_ID, TenantRole.MEMBER, METADATA));

        inTransaction(() -> {
            var organizationMember = organizationMembers.findById(organizationResult.id()).orElseThrow();
            var tenantMember = tenantMembers.findById(tenantResult.id()).orElseThrow();
            assertEquals(organizationId, organizationMember.getOrganization().getId());
            assertEquals(USER_ID, organizationMember.getUserId());
            assertEquals(OrganizationRole.ADMIN, organizationMember.getRole());
            assertEquals(tenantId, tenantMember.getTenant().getId());
            assertEquals(USER_ID, tenantMember.getUserId());
            assertEquals(TenantRole.MEMBER, tenantMember.getRole());
            assertEquals(TenantMembershipStatus.ACTIVE, tenantMember.getStatus());
            assertEquals(METADATA, tenantMember.getMetadata());
            return null;
        });
        assertEquals(NAME, organizationResult.displayName());
        assertEquals(EMAIL, organizationResult.email());
        assertEquals(PICTURE, organizationResult.pictureUri());
        assertEquals(NAME, tenantResult.displayName());
        assertEquals(EMAIL, tenantResult.email());
        assertEquals(PICTURE, tenantResult.pictureUri());
    }

    @Test
    void testWhenOrganizationCandidatesRequested_thenProjectOnlySelectedOrganizationMemberIds() {
        seedOrganizationMember(OTHER_USER_ID);
        seedForeignOrganizationMember(USER_ID);
        when(accounts.searchAccountsExcluding(Set.of(CALLER_ID, OTHER_USER_ID), STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));

        assertEquals(List.of(ACCOUNT), organizationService.getMemberCandidates(organizationId, QUERY));
    }

    @Test
    void testWhenTenantCandidatesRequested_thenExcludeStoredActiveAndSuspendedMembersBeforeIdentitySearch() {
        seedOrganizationMember(USER_ID);
        seedOrganizationMember(OTHER_USER_ID);
        seedOrganizationMember(SUSPENDED_USER_ID);
        seedTenantMember(OTHER_USER_ID, TenantMembershipStatus.ACTIVE);
        seedTenantMember(SUSPENDED_USER_ID, TenantMembershipStatus.SUSPENDED);
        seedForeignOrganizationMember(UUID.randomUUID());
        when(accounts.searchAccounts(Set.of(USER_ID), STRIPPED_QUERY)).thenReturn(List.of(ACCOUNT));

        assertEquals(List.of(ACCOUNT), tenantService.getMemberCandidates(tenantId, QUERY));
    }

    @Test
    void testWhenSuspendedMembershipExists_thenRejectAnotherInsertAndKeepSuspendedRow() {
        seedOrganizationMember(USER_ID);
        var existing = seedTenantMember(USER_ID, TenantMembershipStatus.SUSPENDED);

        assertThrows(ResourceAlreadyExistsException.class, () -> tenantService.createTenantMembership(tenantId,
                new TenantMembershipCreateInput(USER_ID, TenantRole.MEMBER, METADATA)));

        inTransaction(() -> {
            var stored = tenantMembers.findByTenantIdAndUserId(tenantId, USER_ID).orElseThrow();
            assertEquals(existing.getId(), stored.getId());
            assertEquals(TenantMembershipStatus.SUSPENDED, stored.getStatus());
            return null;
        });
        verifyNoInteractions(accounts);
    }

    @ParameterizedTest
    @MethodSource("directoryFailures")
    void testWhenDirectoryFails_thenLeaveCreationRoleAndStatusChangesUncommitted(JanusBaseException failure) {
        when(accounts.findAccounts(Set.of(USER_ID))).thenThrow(failure);

        assertThrows(failure.getClass(), () -> organizationService.createOrganizationMembership(organizationId,
                new OrganizationMembershipCreateInput(USER_ID, OrganizationRole.ADMIN)));
        assertFalse(inTransaction(() -> organizationMembers.existsByOrganizationIdAndUserId(organizationId, USER_ID)));
        var organizationMember = seedOrganizationMember(USER_ID);
        assertThrows(failure.getClass(), () -> organizationService.updateOrganizationMembership(organizationMember.getId(),
                new OrganizationMembershipUpdateInput(OrganizationRole.OWNER)));
        assertThrows(failure.getClass(), () -> tenantService.createTenantMembership(tenantId,
                new TenantMembershipCreateInput(USER_ID, TenantRole.MEMBER, METADATA)));
        assertFalse(inTransaction(() -> tenantMembers.existsByTenantIdAndUserId(tenantId, USER_ID)));
        var tenantMember = seedTenantMember(USER_ID, TenantMembershipStatus.ACTIVE);
        assertThrows(failure.getClass(), () -> tenantService.updateTenantMembership(tenantMember.getId(),
                new TenantMembershipUpdateInput(TenantRole.ADMIN, UPDATED_METADATA)));
        assertThrows(failure.getClass(), () -> tenantService.changeTenantMembershipStatus(
                tenantMember.getId(), TenantMembershipStatus.SUSPENDED));

        assertStoredMembershipsUnchanged(organizationMember.getId(), tenantMember.getId());
    }

    @ParameterizedTest
    @FieldSource("ACCOUNT_PRESENT")
    void testWhenAccountMissingOrInactive_thenRejectBothMembershipInserts(boolean present) {
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(present ? Map.of(USER_ID, INACTIVE_ACCOUNT) : Map.of());

        assertThrows(InvalidRequestException.class, () -> organizationService.createOrganizationMembership(organizationId,
                new OrganizationMembershipCreateInput(USER_ID, OrganizationRole.ADMIN)));
        assertFalse(inTransaction(() -> organizationMembers.existsByOrganizationIdAndUserId(organizationId, USER_ID)));
        seedOrganizationMember(USER_ID);
        assertThrows(InvalidRequestException.class, () -> tenantService.createTenantMembership(tenantId,
                new TenantMembershipCreateInput(USER_ID, TenantRole.MEMBER, METADATA)));

        assertFalse(inTransaction(() -> tenantMembers.existsByTenantIdAndUserId(tenantId, USER_ID)));
    }

    @Test
    void testWhenExistingProfileMissing_thenPreserveStoredStateAndAllowRetryAfterRecovery() {
        var organizationMember = seedOrganizationMember(USER_ID);
        var tenantMember = seedTenantMember(USER_ID, TenantMembershipStatus.ACTIVE);
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of());

        assertThrows(InvalidServiceResponseException.class, () -> organizationService.updateOrganizationMembership(
                organizationMember.getId(), new OrganizationMembershipUpdateInput(OrganizationRole.OWNER)));
        assertThrows(InvalidServiceResponseException.class, () -> tenantService.updateTenantMembership(
                tenantMember.getId(), new TenantMembershipUpdateInput(TenantRole.ADMIN, UPDATED_METADATA)));
        assertThrows(InvalidServiceResponseException.class, () -> tenantService.changeTenantMembershipStatus(
                tenantMember.getId(), TenantMembershipStatus.SUSPENDED));
        assertStoredMembershipsUnchanged(organizationMember.getId(), tenantMember.getId());
        when(accounts.findAccounts(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, ACCOUNT));

        organizationService.updateOrganizationMembership(organizationMember.getId(), new OrganizationMembershipUpdateInput(OrganizationRole.OWNER));
        tenantService.updateTenantMembership(tenantMember.getId(), new TenantMembershipUpdateInput(TenantRole.ADMIN, UPDATED_METADATA));
        tenantService.changeTenantMembershipStatus(tenantMember.getId(), TenantMembershipStatus.SUSPENDED);

        inTransaction(() -> {
            assertEquals(OrganizationRole.OWNER, organizationMembers.findById(organizationMember.getId()).orElseThrow().getRole());
            var stored = tenantMembers.findById(tenantMember.getId()).orElseThrow();
            assertEquals(TenantRole.ADMIN, stored.getRole());
            assertEquals(TenantMembershipStatus.SUSPENDED, stored.getStatus());
            assertEquals(UPDATED_METADATA, stored.getMetadata());
            return null;
        });
    }

    private OrganizationMembershipEntity seedOrganizationMember(UUID userId) {
        return inTransaction(() -> organizationMembers.save(OrganizationMembershipEntity.builder()
                .organization(organizations.getReferenceById(organizationId)).userId(userId).role(OrganizationRole.ADMIN).build()));
    }

    private void seedForeignOrganizationMember(UUID userId) {
        inTransaction(() -> {
            var foreign = organizations.save(OrganizationEntity.builder().name(ORGANIZATION_NAME)
                    .slug(SLUG_PREFIX + UUID.randomUUID()).status(OrganizationStatus.ACTIVE).build());
            organizationMembers.save(OrganizationMembershipEntity.builder().organization(foreign)
                    .userId(userId).role(OrganizationRole.ADMIN).build());
            return null;
        });
    }

    private TenantMembershipEntity seedTenantMember(UUID userId, TenantMembershipStatus status) {
        return inTransaction(() -> tenantMembers.save(TenantMembershipEntity.builder().tenant(tenants.getReferenceById(tenantId))
                .userId(userId).role(TenantRole.MEMBER).status(status).metadata(METADATA).build()));
    }

    private void assertStoredMembershipsUnchanged(UUID organizationMembershipId, UUID tenantMembershipId) {
        inTransaction(() -> {
            assertEquals(OrganizationRole.ADMIN, organizationMembers.findById(organizationMembershipId).orElseThrow().getRole());
            var stored = tenantMembers.findById(tenantMembershipId).orElseThrow();
            assertEquals(TenantRole.MEMBER, stored.getRole());
            assertEquals(TenantMembershipStatus.ACTIVE, stored.getStatus());
            assertEquals(METADATA, stored.getMetadata());
            return null;
        });
    }

    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(_ -> action.get());
    }

    private static Stream<JanusBaseException> directoryFailures() {
        return Stream.of(new ServiceUnavailableException(FAILURE_MESSAGE), new InvalidServiceResponseException(FAILURE_MESSAGE));
    }
}
