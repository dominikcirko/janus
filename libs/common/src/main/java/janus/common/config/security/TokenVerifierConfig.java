package janus.common.config.security;

import janus.common.JwksKeyProvider;
import janus.common.config.cache.RedisCacheConfig;
import janus.common.cache.TenantIssuerCache;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.TenantIssuerClient;
import janus.common.tenancy.TenantRoleClient;
import janus.common.security.token.PublicApiEndpoints;
import janus.common.filters.AccessTokenAuthenticationFilter;
import janus.common.filters.TenantContextFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.HandlerExceptionResolver;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenVerifierProperties.class)
@Import(RedisCacheConfig.class)
public class TokenVerifierConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean(defaultCandidate = false)
    private HttpClient tenantLookupHttpClient() {
        return HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Bean
    private JwksKeyProvider jwksKeyProvider(RestClient.Builder builder,
                                            @Value("${janus.jose.jwks-uri}") URI jwksUri) {
        return new JwksKeyProvider(builder.build(), jwksUri);
    }

    @Bean
    private RestClient tenancyServiceRestClient(RestClient.Builder builder, TokenVerifierProperties properties,
            @Qualifier("tenantLookupHttpClient") HttpClient httpClient) {
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return builder
                .requestFactory(factory)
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
    private AccessTokenVerifier accessTokenVerifier(
            ObjectMapper objectMapper,
            JwksKeyProvider jwksKeyProvider,
            TenantIssuerClient tenantIssuerClient,
            @Qualifier("tenancyServiceRestClient") RestClient restClient,
            TokenVerifierProperties properties,
            @Value("${janus.security.clock-skew-seconds}") long clockSkewSeconds) {

        return new AccessTokenVerifier(objectMapper, clockSkewSeconds, jwksKeyProvider,
                properties.audience(), tenantIssuerClient, new TenantRoleClient(restClient));
    }

    @Bean
    private FilterRegistrationBean<AccessTokenAuthenticationFilter> accessTokenAuthenticationFilter(
            AccessTokenVerifier accessTokenVerifier,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver,
            TokenVerifierProperties properties) {

        var filter = new AccessTokenAuthenticationFilter(accessTokenVerifier, exceptionResolver,
                new PublicApiEndpoints(properties.publicPostPaths(), properties.publicGetPaths()));
        var registration = new FilterRegistrationBean<>(filter);
        registration.setUrlPatterns(properties.protectedPaths());
        registration.setOrder(0);
        return registration;
    }

    @Bean
    private FilterRegistrationBean<TenantContextFilter> tenantContextFilter(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver,
            TokenVerifierProperties properties) {

        var filter = new TenantContextFilter(exceptionResolver,
                new PublicApiEndpoints(properties.publicPostPaths(), properties.publicGetPaths()));
        var registration = new FilterRegistrationBean<>(filter);
        registration.setUrlPatterns(properties.protectedPaths());
        registration.setOrder(1);
        return registration;
    }
}
