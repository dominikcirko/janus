package janus.tenancy.tenant.application.service;

import jakarta.persistence.EntityManager;
import janus.TestcontainersConfiguration;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.tenancy.TenantRole;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationRepository;
import janus.tenancy.organization.adapter.out.persistence.OrganizationCreationPermissionRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationMembershipRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationEntity;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationMembershipPersistenceMapperImpl;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationPersistenceMapperImpl;
import janus.tenancy.organization.application.service.OrganizationAccess;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantMembershipRepository;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantRepository;
import janus.tenancy.tenant.adapter.out.persistence.TenantMembershipRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.TenantRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantMembershipPersistenceMapperImpl;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantPersistenceMapperImpl;
import janus.tenancy.tenant.application.mapper.TenantMapperImpl;
import janus.tenancy.tenant.application.port.out.TenantIssuerCacheInvalidator;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import janus.tenancy.tenant.testdata.TenantTestDataFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Map;

import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest(useDefaultFilters = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        TenantService.class,
        TenantAccess.class,
        TenantMembershipRepositoryAdapter.class,
        TenantMembershipPersistenceMapperImpl.class,
        OrganizationAccess.class,
        OrganizationMembershipRepositoryAdapter.class,
        OrganizationMembershipPersistenceMapperImpl.class,
        OrganizationCreationPermissionRepositoryAdapter.class,
        TenantRepositoryAdapter.class,
        TenantPersistenceMapperImpl.class,
        TenantMapperImpl.class,
        OrganizationRepositoryAdapter.class,
        OrganizationPersistenceMapperImpl.class,
        JpaAuditingConfig.class,
        TestcontainersConfiguration.class
})
public class TenantServiceIntegrationTest {

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JpaTenantRepository tenantRepository;

    @Autowired
    private JpaOrganizationRepository organizationRepository;

    @Autowired
    private JpaTenantMembershipRepository membershipRepository;

    @MockitoBean
    private TenantIssuerCacheInvalidator issuerCacheInvalidatorMock;

    @Autowired
    private EntityManager entityManager;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWhenTenantInputValid_thenPersistTenant() {
        var organization = OrganizationEntity.builder()
                .name("Tenant Test Organization")
                .slug("tenant-test-organization")
                .status(OrganizationStatus.ACTIVE)
                .build();
        var savedOrganization = organizationRepository.saveAndFlush(organization);
        var input = TenantTestDataFactory.createValidInput();

        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(TEST_USER_ID, null, List.of()));

        var result = tenantService.createTenant(savedOrganization.getId(), input);
        entityManager.flush();
        entityManager.clear();

        var persistedTenant = tenantRepository.findById(result.id()).orElseThrow();

        assertEquals(savedOrganization.getId(), persistedTenant.getOrganization().getId());
        assertEquals(input.name(), persistedTenant.getName());
        assertEquals(input.slug(), persistedTenant.getSlug());
        assertEquals(input.environment(), persistedTenant.getEnvironment());
        assertEquals(TenantStatus.ACTIVE, persistedTenant.getStatus());
        assertEquals(input.issuer(), persistedTenant.getIssuer());
        var ownerMembership = membershipRepository.findByTenantIdAndUserId(result.id(), TEST_USER_ID).orElseThrow();
        assertEquals(TenantRole.OWNER, ownerMembership.getRole());
        assertEquals(TenantMembershipStatus.ACTIVE, ownerMembership.getStatus());
        assertEquals(Map.of(), ownerMembership.getMetadata());
    }
}
