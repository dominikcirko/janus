package janus.tenancy.tenant.application.service;

import jakarta.persistence.EntityManager;
import janus.TestcontainersConfiguration;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.tenancy.TenantRole;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationRepository;
import janus.tenancy.organization.adapter.out.persistence.OrganizationCreationPermissionRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationMembershipRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationEntity;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationMembershipPersistenceMapperImpl;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantMembershipRepository;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantRepository;
import janus.tenancy.tenant.adapter.out.persistence.TenantMembershipRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.TenantRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.entity.TenantEntity;
import janus.tenancy.tenant.adapter.out.persistence.entity.TenantMembershipEntity;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantMembershipPersistenceMapperImpl;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantPersistenceMapperImpl;
import janus.tenancy.tenant.application.mapper.TenantMembershipMapperImpl;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipUpdateInput;
import janus.tenancy.tenant.domain.type.TenantEnvironment;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory;
import janus.tenancy.testhelper.MembershipConcurrencyTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationMembershipRepository;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationMembershipEntity;
import janus.tenancy.organization.domain.type.OrganizationRole;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anySet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

@DataJpaTest(useDefaultFilters = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({
        TenantMembershipService.class,
        TenantAccess.class,
        OrganizationMembershipRepositoryAdapter.class,
        OrganizationMembershipPersistenceMapperImpl.class,
        OrganizationCreationPermissionRepositoryAdapter.class,
        TenantMembershipRepositoryAdapter.class,
        TenantMembershipPersistenceMapperImpl.class,
        TenantMembershipMapperImpl.class,
        TenantRepositoryAdapter.class,
        TenantPersistenceMapperImpl.class,
        JpaAuditingConfig.class,
        TestcontainersConfiguration.class
})
public class TenantMembershipServiceIntegrationTest extends MembershipConcurrencyTestSupport {

    private static final UUID OWNER_USER_ID = UUID.fromString("1b8c2f80-faf1-46f2-b589-ee3f9e98fe6c");
    private static final UUID OTHER_OWNER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final String CONCURRENT_ORGANIZATION_NAME = "Concurrent organization";
    private static final String CONCURRENT_TENANT_NAME = "Concurrent tenant";
    private static final String CONCURRENT_SLUG_PREFIX = "concurrent-";
    private static final String CONCURRENT_ISSUER_PREFIX = "https://janus.example/concurrent/";
    private static final long ONE_SUCCESS = 1L;
    private static final long ONE_OWNER = 1L;

    @MockitoBean
    private MemberAccountDirectory accountsMock;

    @Autowired
    private TenantMembershipService tenantMembershipService;

    @Autowired
    private JpaTenantMembershipRepository tenantMembershipRepository;

    @Autowired
    private JpaTenantRepository tenantRepository;

    @Autowired
    private JpaOrganizationRepository organizationRepository;

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JpaOrganizationMembershipRepository organizationMembers;

    @BeforeEach
    void setUpAccountDirectory() {
        when(accountsMock.findAccounts(anySet())).thenAnswer(invocation -> {
            Set<UUID> ids = invocation.getArgument(0);
            return ids.stream().map(id -> new MemberAccount(id, "Test member", "member@example.test", null, true))
                    .collect(Collectors.toMap(MemberAccount::userId, Function.identity()));
        });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWhenTenantMembershipInputValid_thenPersistMembership() {
        var organization = OrganizationEntity.builder()
                .name("Membership Test Organization")
                .slug("membership-test-organization")
                .status(OrganizationStatus.ACTIVE)
                .build();
        var savedOrganization = organizationRepository.saveAndFlush(organization);
        var tenant = TenantEntity.builder()
                .organization(savedOrganization)
                .name("Membership Test Tenant")
                .slug("membership-test-tenant")
                .environment(TenantEnvironment.DEVELOPMENT)
                .status(TenantStatus.ACTIVE)
                .issuer("https://janus.example.com/membership-test-tenant")
                .build();
        var savedTenant = tenantRepository.saveAndFlush(tenant);
        var ownerMembership = TenantMembershipEntity.builder()
                .tenant(savedTenant)
                .userId(OWNER_USER_ID)
                .role(TenantRole.OWNER)
                .status(TenantMembershipStatus.ACTIVE)
                .metadata(Map.of())
                .build();
        tenantMembershipRepository.saveAndFlush(ownerMembership);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(OWNER_USER_ID, null, List.of()));
        var input = TenantMembershipTestDataFactory.createValidInput();
        organizationMembers.saveAndFlush(OrganizationMembershipEntity.builder().organization(savedOrganization)
                .userId(input.userId()).role(OrganizationRole.ADMIN).build());

        var result = tenantMembershipService.createTenantMembership(savedTenant.getId(), input);
        entityManager.flush();
        entityManager.clear();

        var persistedMembership = tenantMembershipRepository.findById(result.id()).orElseThrow();

        assertEquals(savedTenant.getId(), persistedMembership.getTenant().getId());
        assertEquals(input.userId(), persistedMembership.getUserId());
        assertEquals(input.role(), persistedMembership.getRole());
        assertEquals(TenantMembershipStatus.ACTIVE, persistedMembership.getStatus());
        assertEquals(input.metadata(), persistedMembership.getMetadata());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("ownerChanges")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void testWhenOwnersChangeConcurrently_thenKeepOneActiveOwner(
            String name, BiConsumer<TenantMembershipService, UUID> change) throws Exception {
        var owners = createTwoOwners();
        var tenantId = owners.getFirst().getTenant().getId();

        var outcomes = runContendingChanges(
                () -> tenantRepository.findByIdForUpdate(tenantId).orElseThrow(),
                () -> asUser(OWNER_USER_ID,
                        () -> change.accept(tenantMembershipService, owners.getFirst().getId())),
                () -> asUser(OTHER_OWNER_USER_ID,
                        () -> change.accept(tenantMembershipService, owners.getLast().getId())));

        assertEquals(ONE_SUCCESS, outcomes.stream().filter(Optional::isEmpty).count());
        assertInstanceOf(ForbiddenException.class,
                outcomes.stream().flatMap(Optional::stream).findFirst().orElseThrow());
        assertEquals(Long.valueOf(ONE_OWNER), inTransaction(() ->
                tenantMembershipRepository.countByTenantIdAndRoleAndStatus(
                        tenantId, TenantRole.OWNER, TenantMembershipStatus.ACTIVE)));
    }

    private List<TenantMembershipEntity> createTwoOwners() {
        return inTransaction(() -> {
            var organization = organizationRepository.save(OrganizationEntity.builder()
                    .name(CONCURRENT_ORGANIZATION_NAME)
                    .slug(CONCURRENT_SLUG_PREFIX + UUID.randomUUID())
                    .status(OrganizationStatus.ACTIVE)
                    .build());
            var tenant = tenantRepository.save(TenantEntity.builder()
                    .organization(organization).name(CONCURRENT_TENANT_NAME)
                    .slug(CONCURRENT_SLUG_PREFIX + UUID.randomUUID())
                    .issuer(CONCURRENT_ISSUER_PREFIX + UUID.randomUUID())
                    .environment(TenantEnvironment.DEVELOPMENT).status(TenantStatus.ACTIVE).build());
            var first = tenantMembershipRepository.save(TenantMembershipEntity.builder()
                    .tenant(tenant).userId(OWNER_USER_ID).role(TenantRole.OWNER)
                    .status(TenantMembershipStatus.ACTIVE).metadata(Map.of()).build());
            var second = tenantMembershipRepository.save(TenantMembershipEntity.builder()
                    .tenant(tenant).userId(OTHER_OWNER_USER_ID).role(TenantRole.OWNER)
                    .status(TenantMembershipStatus.ACTIVE).metadata(Map.of()).build());
            return List.of(first, second);
        });
    }

    private static Stream<Arguments> ownerChanges() {
        return Stream.of(
                ownerChange("demotion", (service, id) -> service.updateTenantMembership(
                        id, new TenantMembershipUpdateInput(TenantRole.MEMBER, Map.of()))),
                ownerChange("suspension", (service, id) -> service.changeTenantMembershipStatus(
                        id, TenantMembershipStatus.SUSPENDED)),
                ownerChange("deletion", TenantMembershipService::deleteTenantMembership));
    }

    private static Arguments ownerChange(String name, BiConsumer<TenantMembershipService, UUID> change) {
        return Arguments.of(name, change);
    }
}
