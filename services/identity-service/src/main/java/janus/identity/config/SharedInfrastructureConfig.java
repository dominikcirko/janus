package janus.identity.config;

import janus.common.TenantIdentifierResolver;
import janus.common.config.ApiVersioningConfig;
import janus.common.config.JpaAuditingConfig;
import janus.common.config.PasswordEncodingConfig;
import janus.common.config.TokenVerifierConfig;
import janus.common.config.TokenVerifierProperties;
import janus.identity.user.adapter.in.web.InternalAuthenticationController;
import janus.identity.user.adapter.in.web.InternalRegistrationController;
import janus.identity.user.adapter.in.web.security.InternalCredentialAuthenticationFilter;
import janus.identity.user.adapter.out.http.TenancyServiceTenantRoleLookup;
import janus.identity.user.application.port.out.TenantRoleLookup;
import org.hibernate.cfg.MultiTenancySettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@Import({ApiVersioningConfig.class, JpaAuditingConfig.class, TokenVerifierConfig.class, PasswordEncodingConfig.class})
public class SharedInfrastructureConfig {

    @Bean
    private TenantRoleLookup tenantRoleLookup(RestClient.Builder builder, TokenVerifierProperties properties) {
        var restClient = builder
                .baseUrl(properties.tenantIssuerServiceUrl().toString())
                .defaultHeaders(headers -> headers.setBearerAuth(properties.tenantIssuerServiceToken()))
                .build();
        return new TenancyServiceTenantRoleLookup(restClient);
    }

    @Bean
    private FilterRegistrationBean<InternalCredentialAuthenticationFilter> internalCredentialAuthenticationFilter(
            @Value("${janus.security.credential-verification-service-token:}") String serviceToken) {
        var filter = new InternalCredentialAuthenticationFilter(serviceToken);
        var registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns(InternalAuthenticationController.PATH, InternalRegistrationController.PATH);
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
