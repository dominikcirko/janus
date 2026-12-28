package janus.identity.config;

import janus.common.TenantIdentifierResolver;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.PasswordEncodingConfig;
import janus.common.config.security.TokenVerifierConfig;
import janus.common.tenancy.TenantRoleClient;
import janus.identity.onboarding.adapter.in.web.InternalOrganizationOwnerRegistrationController;
import janus.identity.user.adapter.in.web.InternalAuthenticationController;
import janus.identity.user.adapter.in.web.InternalRegistrationController;
import janus.identity.user.adapter.in.web.security.InternalCredentialAuthenticationFilter;
import janus.identity.user.adapter.out.http.TenancyServiceTenantRoleLookup;
import janus.identity.user.application.port.out.TenantRoleLookup;
import org.hibernate.cfg.MultiTenancySettings;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class, JpaAuditingConfig.class,
        TokenVerifierConfig.class, PasswordEncodingConfig.class})
public class SharedInfrastructureConfig {

    @Bean
    private TenantRoleLookup tenantRoleLookup(@Qualifier("tenancyServiceRestClient") RestClient restClient) {
        return new TenancyServiceTenantRoleLookup(new TenantRoleClient(restClient));
    }

    @Bean
    private FilterRegistrationBean<InternalCredentialAuthenticationFilter> internalCredentialAuthenticationFilter(
            @Value("${janus.security.credential-verification-service-token}") String serviceToken) {
        var filter = new InternalCredentialAuthenticationFilter(serviceToken);
        var registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns(InternalAuthenticationController.PATH, InternalRegistrationController.PATH);
        return registration;
    }

    @Bean
    private FilterRegistrationBean<InternalCredentialAuthenticationFilter> organizationOwnerAuthenticationFilter(
            @Value("${janus.security.organization-onboarding-service-token}") String serviceToken) {
        if (serviceToken.isBlank()) {
            throw new InvalidConfigurationException(
                    "janus.security.organization-onboarding-service-token must not be blank");
        }
        var registration = new FilterRegistrationBean<>(new InternalCredentialAuthenticationFilter(serviceToken));
        registration.setName("organizationOwnerAuthenticationFilter");
        registration.addUrlPatterns(InternalOrganizationOwnerRegistrationController.PATH);
        return registration;
    }

    @Bean
    private TenantIdentifierResolver tenantIdentifierResolver() {
        return new TenantIdentifierResolver();
    }

    @Bean
    private HibernatePropertiesCustomizer tenantHibernateProperties(
            TenantIdentifierResolver tenantIdentifierResolver) {
        return properties -> properties.put(
                MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, tenantIdentifierResolver
        );
    }
}
