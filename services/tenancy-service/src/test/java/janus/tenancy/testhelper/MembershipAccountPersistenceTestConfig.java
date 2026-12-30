package janus.tenancy.testhelper;

import janus.TestcontainersConfiguration;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.security.authorization.ScopeAccess;
import janus.tenancy.organization.adapter.out.persistence.OrganizationCreationPermissionRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationMembershipRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.OrganizationRepositoryAdapter;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationMembershipPersistenceMapperImpl;
import janus.tenancy.organization.adapter.out.persistence.mapper.OrganizationPersistenceMapperImpl;
import janus.tenancy.organization.application.mapper.OrganizationMembershipMapperImpl;
import janus.tenancy.organization.application.service.OrganizationAccess;
import janus.tenancy.organization.application.service.OrganizationMembershipService;
import janus.tenancy.tenant.adapter.out.persistence.TenantMembershipRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.TenantRepositoryAdapter;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantMembershipPersistenceMapperImpl;
import janus.tenancy.tenant.adapter.out.persistence.mapper.TenantPersistenceMapperImpl;
import janus.tenancy.tenant.application.mapper.TenantMembershipMapperImpl;
import janus.tenancy.tenant.application.service.TenantAccess;
import janus.tenancy.tenant.application.service.TenantMembershipService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@TestConfiguration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import({OrganizationMembershipService.class, OrganizationAccess.class, OrganizationMembershipMapperImpl.class,
        OrganizationMembershipRepositoryAdapter.class, OrganizationMembershipPersistenceMapperImpl.class,
        OrganizationRepositoryAdapter.class, OrganizationPersistenceMapperImpl.class,
        OrganizationCreationPermissionRepositoryAdapter.class,
        TenantMembershipService.class, TenantAccess.class, TenantMembershipMapperImpl.class,
        TenantMembershipRepositoryAdapter.class, TenantMembershipPersistenceMapperImpl.class,
        TenantRepositoryAdapter.class, TenantPersistenceMapperImpl.class,
        JpaAuditingConfig.class, TestcontainersConfiguration.class})
public class MembershipAccountPersistenceTestConfig {

    @Bean
    private ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }
}
