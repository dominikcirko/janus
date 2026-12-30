package janus.tenancy.testhelper;

import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.common.security.authorization.ScopeAccess;
import janus.tenancy.organization.adapter.in.web.mapper.OrganizationMembershipWebMapperImpl;
import janus.tenancy.organization.application.mapper.OrganizationMembershipMapperImpl;
import janus.tenancy.organization.application.service.OrganizationAccess;
import janus.tenancy.organization.application.service.OrganizationMembershipService;
import janus.tenancy.tenant.adapter.in.web.mapper.TenantMembershipWebMapperImpl;
import janus.tenancy.tenant.application.mapper.TenantMembershipMapperImpl;
import janus.tenancy.tenant.application.service.TenantAccess;
import janus.tenancy.tenant.application.service.TenantMembershipService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@TestConfiguration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class,
        OrganizationMembershipService.class, OrganizationAccess.class, OrganizationMembershipMapperImpl.class,
        OrganizationMembershipWebMapperImpl.class, TenantMembershipService.class, TenantAccess.class,
        TenantMembershipMapperImpl.class, TenantMembershipWebMapperImpl.class})
public class MembershipAccountWebTestConfig {

    @Bean
    private ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }
}
