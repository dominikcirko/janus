package janus.tenancy.onboarding.application.service.testhelper;

import janus.TestcontainersConfiguration;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.tenancy.onboarding.adapter.out.persistence.OrganizationOnboardingRepositoryAdapter;
import janus.tenancy.onboarding.adapter.out.persistence.mapper.OrganizationOnboardingPersistenceMapperImpl;
import janus.tenancy.onboarding.application.service.OrganizationOnboardingService;
import janus.tenancy.organization.adapter.out.persistence.OrganizationMembershipRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationMembershipPersistenceMapperImpl;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationPersistenceMapperImpl;
import janus.tenancy.tenant.adapter.out.persistence.TenantMembershipRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.TenantRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantMembershipPersistenceMapperImpl;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantPersistenceMapperImpl;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({OrganizationOnboardingService.class, OrganizationOnboardingRepositoryAdapter.class,
        OrganizationOnboardingPersistenceMapperImpl.class, OrganizationRepositoryAdapter.class,
        OrganizationPersistenceMapperImpl.class, OrganizationMembershipRepositoryAdapter.class,
        OrganizationMembershipPersistenceMapperImpl.class, TenantRepositoryAdapter.class,
        TenantPersistenceMapperImpl.class, TenantMembershipRepositoryAdapter.class,
        TenantMembershipPersistenceMapperImpl.class, JpaAuditingConfig.class, TestcontainersConfiguration.class})
public class OrganizationOnboardingPersistenceTestConfig {
}
