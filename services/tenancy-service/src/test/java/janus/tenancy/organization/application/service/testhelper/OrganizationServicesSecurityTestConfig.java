package janus.tenancy.organization.application.service.testhelper;

import janus.common.security.authorization.ScopeAccess;
import janus.tenancy.organization.application.service.OrganizationAccess;
import janus.tenancy.organization.application.service.OrganizationMembershipService;
import janus.tenancy.organization.application.service.OrganizationService;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@TestConfiguration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import({OrganizationService.class, OrganizationMembershipService.class, OrganizationAccess.class})
public class OrganizationServicesSecurityTestConfig {

    @Bean
    private ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }
}
