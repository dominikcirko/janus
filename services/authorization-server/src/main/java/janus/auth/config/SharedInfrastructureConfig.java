package janus.auth.config;

import janus.auth.oauth2.client.adapter.out.persistence.HibernateClientTenantLookup;
import janus.auth.oauth2.authorization.application.port.out.UserAuthorityLookup;
import janus.auth.oauth2.token.application.port.out.TenantIssuerLookup;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.security.token.TenantIssuerClient;
import janus.common.security.token.exception.InvalidAccessTokenException;
import janus.auth.oauth2.authorization.adapter.out.http.UserAuthorityClient;
import janus.auth.properties.LoginThrottleProperties;
import janus.auth.properties.TokenCleanupProperties;
import janus.auth.properties.TokenExchangeProperties;
import janus.common.TenantIdentifierResolver;
import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.PasswordEncodingConfig;
import janus.common.config.security.TokenVerifierConfig;
import org.hibernate.cfg.MultiTenancySettings;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({TokenExchangeProperties.class, LoginThrottleProperties.class, TokenCleanupProperties.class})
@EnableScheduling
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class, JpaAuditingConfig.class,
        TokenVerifierConfig.class, PasswordEncodingConfig.class})
public class SharedInfrastructureConfig {

    @Bean
    private UserAuthorityLookup userAuthorityLookup(
            @Qualifier("tenancyServiceRestClient") RestClient restClient) {
        var client = new UserAuthorityClient(restClient);
        return client::find;
    }

    @Bean
    private TenantIssuerLookup tenantIssuerLookup(TenantIssuerClient client) {
        return tenantId -> {
            try {
                return client.getIssuer(tenantId);
            } catch (InvalidAccessTokenException _) {
                throw new TokenException(TokenError.INVALID_GRANT, "Authorization tenant no longer exists");
            }
        };
    }

    @Bean
    private TenantIdentifierResolver tenantIdentifierResolver() {
        return new TenantIdentifierResolver();
    }

    @Bean
    private HibernatePropertiesCustomizer tenantHibernateProperties(
            HibernateClientTenantLookup tenantIdentifierResolver) {
        return properties -> properties.put(
                MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, tenantIdentifierResolver
        );
    }
}
