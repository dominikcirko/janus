package janus.common.config;

import janus.common.JwksKeyProvider;
import janus.common.cache.TenantIssuerCache;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.TenantIssuerClient;
import janus.common.tenancy.TenantRoleClient;
import janus.common.tenancy.UserAuthorityClient;
import janus.common.filters.AccessTokenAuthenticationFilter;
import janus.common.filters.TenantContextFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.HandlerExceptionResolver;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenVerifierProperties.class)
@Import(RedisCacheConfig.class)
public class TokenVerifierConfig {

    @Bean
    private JwksKeyProvider jwksKeyProvider(RestClient.Builder builder,
                                            @Value("${janus.jose.jwks-uri}") URI jwksUri) {
        return new JwksKeyProvider(builder.build(), jwksUri);
    }

    @Bean
    private RestClient tenancyServiceRestClient(RestClient.Builder builder, TokenVerifierProperties properties) {
        return builder
                .baseUrl(properties.tenantIssuerServiceUrl().toString())
                .defaultHeaders(headers -> headers.setBearerAuth(properties.tenantIssuerServiceToken()))
                .build();
    }

    @Bean
    private TenantIssuerClient tenantIssuerClient(
            @Qualifier("tenancyServiceRestClient") RestClient restClient, TenantIssuerCache issuerCache) {
        return new TenantIssuerClient(restClient, issuerCache);
    }

    @Bean
    private TenantRoleClient tenantRoleClient(@Qualifier("tenancyServiceRestClient") RestClient restClient) {
        return new TenantRoleClient(restClient);
    }

    @Bean
    private UserAuthorityClient userAuthorityClient(@Qualifier("tenancyServiceRestClient") RestClient restClient) {
        return new UserAuthorityClient(restClient);
    }

    @Bean
    private AccessTokenVerifier accessTokenVerifier(
            ObjectMapper objectMapper,
            JwksKeyProvider jwksKeyProvider,
            TenantIssuerClient tenantIssuerClient,
            TokenVerifierProperties properties,
            @Value("${janus.security.clock-skew-seconds}") long clockSkewSeconds) {

        return new AccessTokenVerifier(objectMapper, clockSkewSeconds, jwksKeyProvider,
                properties.audience(), tenantIssuerClient);
    }

    @Bean
    private FilterRegistrationBean<AccessTokenAuthenticationFilter> accessTokenAuthenticationFilter(
            AccessTokenVerifier accessTokenVerifier,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver,
            TokenVerifierProperties properties) {

        var filter = new AccessTokenAuthenticationFilter(accessTokenVerifier, exceptionResolver);
        var registration = new FilterRegistrationBean<>(filter);
        registration.setUrlPatterns(properties.protectedPaths());
        registration.setOrder(0);
        return registration;
    }

    @Bean
    private FilterRegistrationBean<TenantContextFilter> tenantContextFilter(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver,
            TokenVerifierProperties properties) {

        var filter = new TenantContextFilter(exceptionResolver);
        var registration = new FilterRegistrationBean<>(filter);
        registration.setUrlPatterns(properties.protectedPaths());
        registration.setOrder(1);
        return registration;
    }
}
