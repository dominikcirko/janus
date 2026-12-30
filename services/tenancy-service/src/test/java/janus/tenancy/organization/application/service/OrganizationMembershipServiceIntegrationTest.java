package janus.tenancy.organization.application.service;

import jakarta.persistence.EntityManager;
import janus.TestcontainersConfiguration;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationMembershipRepository;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationRepository;
import janus.tenancy.organization.adapter.out.persistence.OrganizationCreationPermissionRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationMembershipRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationEntity;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationMembershipEntity;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationMembershipPersistenceMapperImpl;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationPersistenceMapperImpl;
import janus.tenancy.organization.application.mapper.OrganizationMembershipMapperImpl;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembershipUpdateInput;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory;
import janus.tenancy.testhelper.MembershipConcurrencyTestSupport;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.when;

@DataJpaTest(useDefaultFilters = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({
        OrganizationMembershipService.class,
        OrganizationAccess.class,
        OrganizationCreationPermissionRepositoryAdapter.class,
        OrganizationMembershipRepositoryAdapter.class,
        OrganizationMembershipPersistenceMapperImpl.class,
        OrganizationMembershipMapperImpl.class,
        OrganizationRepositoryAdapter.class,
        OrganizationPersistenceMapperImpl.class,
        JpaAuditingConfig.class,
        TestcontainersConfiguration.class
})
public class OrganizationMembershipServiceIntegrationTest extends MembershipConcurrencyTestSupport {

    private static final UUID OWNER_USER_ID = UUID.fromString("1b8c2f80-faf1-46f2-b589-ee3f9e98fe6c");
    private static final UUID OTHER_OWNER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final String CONCURRENT_ORGANIZATION_NAME = "Concurrent organization";
    private static final String CONCURRENT_SLUG_PREFIX = "concurrent-";
    private static final long ONE_SUCCESS = 1L;
    private static final long ONE_OWNER = 1L;
    private static final String ACCOUNT_EMAIL = "member@example.test";

    @MockitoBean
    private MemberAccountDirectory accountsMock;

    @Autowired
    private OrganizationMembershipService organizationMembershipService;

    @Autowired
    private JpaOrganizationMembershipRepository organizationMembershipRepository;

    @Autowired
    private JpaOrganizationRepository organizationRepository;

    @Autowired
    private EntityManager entityManager;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWhenOrganizationMembershipInputValid_thenPersistMembership() {
        var organization = OrganizationEntity.builder()
                .name("Membership Test Organization")
                .slug("organization-membership-test")
                .status(OrganizationStatus.ACTIVE)
                .build();
        var savedOrganization = organizationRepository.saveAndFlush(organization);
        var ownerMembership = OrganizationMembershipEntity.builder()
                .organization(savedOrganization)
                .userId(OWNER_USER_ID)
                .role(OrganizationRole.OWNER)
                .build();
        organizationMembershipRepository.saveAndFlush(ownerMembership);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(OWNER_USER_ID, null, List.of()));
        var input = OrganizationMembershipTestDataFactory.createValidInput();
        when(accountsMock.findAccounts(Set.of(input.userId())))
                .thenReturn(Map.of(input.userId(), new MemberAccount(input.userId(), null, ACCOUNT_EMAIL, null, true)));

        var result = organizationMembershipService.createOrganizationMembership(savedOrganization.getId(), input);
        entityManager.flush();
        entityManager.clear();

        var persistedMembership = organizationMembershipRepository.findById(result.id()).orElseThrow();

        assertEquals(savedOrganization.getId(), persistedMembership.getOrganization().getId());
        assertEquals(input.userId(), persistedMembership.getUserId());
        assertEquals(input.role(), persistedMembership.getRole());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("ownerChanges")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void testWhenOwnersChangeConcurrently_thenKeepOneOwner(
            String name, BiConsumer<OrganizationMembershipService, UUID> change) throws Exception {
        var owners = createTwoOwners();
        var organizationId = owners.getFirst().getOrganization().getId();
        var ownerAccount = new MemberAccount(OWNER_USER_ID, null, ACCOUNT_EMAIL, null, true);
        var otherOwnerAccount = new MemberAccount(OTHER_OWNER_USER_ID, null, ACCOUNT_EMAIL, null, true);
        when(accountsMock.findAccounts(Set.of(OWNER_USER_ID))).thenReturn(Map.of(OWNER_USER_ID, ownerAccount));
        when(accountsMock.findAccounts(Set.of(OTHER_OWNER_USER_ID))).thenReturn(Map.of(OTHER_OWNER_USER_ID, otherOwnerAccount));

        var outcomes = runContendingChanges(
                () -> organizationRepository.findByIdForUpdate(organizationId).orElseThrow(),
                () -> asUser(OWNER_USER_ID,
                        () -> change.accept(organizationMembershipService, owners.getFirst().getId())),
                () -> asUser(OTHER_OWNER_USER_ID,
                        () -> change.accept(organizationMembershipService, owners.getLast().getId())));

        assertEquals(ONE_SUCCESS, outcomes.stream().filter(Optional::isEmpty).count());
        assertInstanceOf(ForbiddenException.class,
                outcomes.stream().flatMap(Optional::stream).findFirst().orElseThrow());
        assertEquals(Long.valueOf(ONE_OWNER), inTransaction(() ->
                organizationMembershipRepository.countByOrganizationIdAndRole(organizationId, OrganizationRole.OWNER)));
    }

    private List<OrganizationMembershipEntity> createTwoOwners() {
        return inTransaction(() -> {
            var organization = organizationRepository.save(OrganizationEntity.builder()
                    .name(CONCURRENT_ORGANIZATION_NAME)
                    .slug(CONCURRENT_SLUG_PREFIX + UUID.randomUUID())
                    .status(OrganizationStatus.ACTIVE)
                    .build());
            var first = organizationMembershipRepository.save(OrganizationMembershipEntity.builder()
                    .organization(organization).userId(OWNER_USER_ID).role(OrganizationRole.OWNER).build());
            var second = organizationMembershipRepository.save(OrganizationMembershipEntity.builder()
                    .organization(organization).userId(OTHER_OWNER_USER_ID).role(OrganizationRole.OWNER).build());
            return List.of(first, second);
        });
    }

    private static Stream<Arguments> ownerChanges() {
        return Stream.of(
                ownerChange("demotion", (service, id) -> service.updateOrganizationMembership(
                        id, new OrganizationMembershipUpdateInput(OrganizationRole.ADMIN))),
                ownerChange("deletion", OrganizationMembershipService::deleteOrganizationMembership));
    }

    private static Arguments ownerChange(String name, BiConsumer<OrganizationMembershipService, UUID> change) {
        return Arguments.of(name, change);
    }
}
