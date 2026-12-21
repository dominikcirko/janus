package janus.logging.log.adapter.in.web.testhelper;

import janus.common.config.security.AbstractApiSecurityConfig;
import janus.common.config.security.TokenVerifierProperties;
import janus.common.filters.AccessTokenAuthenticationFilter;
import janus.common.filters.TenantContextFilter;
import janus.common.security.token.AccessTokenVerifier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.net.URI;
import java.util.List;

@TestConfiguration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class LogEntryApiSecurityTestConfig extends AbstractApiSecurityConfig {

    private static final String PROTECTED_PATH = "/api/*";

    @Bean
    private TokenVerifierProperties tokenVerifierProperties() {
        return new TokenVerifierProperties("janus-api", URI.create("https://tenancy.example.test"),
                "test-internal-token", List.of(PROTECTED_PATH));
    }

    @Bean
    private FilterRegistrationBean<AccessTokenAuthenticationFilter> accessTokenFilter(
            AccessTokenVerifier verifier,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        var registration = new FilterRegistrationBean<>(new AccessTokenAuthenticationFilter(verifier, resolver));
        registration.addUrlPatterns(PROTECTED_PATH);
        registration.setOrder(0);
        return registration;
    }

    @Bean
    private FilterRegistrationBean<TenantContextFilter> tenantContextFilter(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        var registration = new FilterRegistrationBean<>(new TenantContextFilter(resolver));
        registration.addUrlPatterns(PROTECTED_PATH);
        registration.setOrder(1);
        return registration;
    }
}
