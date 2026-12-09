package janus.tenancy.tenant.application.service.testhelper;

import janus.common.security.authorization.ScopeAccess;
import janus.tenancy.organization.application.service.OrganizationAccess;
import janus.tenancy.tenant.application.service.TenantAccess;
import janus.tenancy.tenant.application.service.TenantMembershipService;
import janus.tenancy.tenant.application.service.TenantService;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@TestConfiguration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import({TenantService.class, TenantMembershipService.class, TenantAccess.class, OrganizationAccess.class})
public class TenantServicesSecurityTestConfig {

    @Bean
    private ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }
}
