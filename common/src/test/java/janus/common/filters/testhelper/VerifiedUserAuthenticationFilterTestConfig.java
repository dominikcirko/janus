package janus.common.filters.testhelper;

import janus.common.config.security.AbstractApiSecurityConfig;
import janus.common.config.security.TokenVerifierProperties;
import janus.common.filters.AccessTokenAuthenticationFilter;
import janus.common.filters.TenantContextFilter;
import janus.common.security.authorization.testhelper.ScopeAccessTestController;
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

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_AUDIENCE;

@TestConfiguration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class VerifiedUserAuthenticationFilterTestConfig extends AbstractApiSecurityConfig {

    private static final String PROTECTED_PATH = ScopeAccessTestController.PATH + "/*";
    private static final String HANDLER_EXCEPTION_RESOLVER = "handlerExceptionResolver";
    private static final URI TENANCY_SERVICE_URL = URI.create("http://tenancy.example.com");
    private static final String SERVICE_TOKEN = "test-service-token";

    @Bean
    private TokenVerifierProperties tokenVerifierProperties() {
        return new TokenVerifierProperties(TEST_AUDIENCE, TENANCY_SERVICE_URL, SERVICE_TOKEN, List.of(PROTECTED_PATH));
    }

    @Bean
    private FilterRegistrationBean<AccessTokenAuthenticationFilter> accessTokenAuthenticationFilter(
            AccessTokenVerifier accessTokenVerifier,
            @Qualifier(HANDLER_EXCEPTION_RESOLVER) HandlerExceptionResolver exceptionResolver) {
        var registration = new FilterRegistrationBean<>(
                new AccessTokenAuthenticationFilter(accessTokenVerifier, exceptionResolver));
        registration.addUrlPatterns(PROTECTED_PATH);
        registration.setOrder(0);
        return registration;
    }

    @Bean
    private FilterRegistrationBean<TenantContextFilter> tenantContextFilter(
            @Qualifier(HANDLER_EXCEPTION_RESOLVER) HandlerExceptionResolver exceptionResolver) {
        var registration = new FilterRegistrationBean<>(new TenantContextFilter(exceptionResolver));
        registration.addUrlPatterns(PROTECTED_PATH);
        registration.setOrder(1);
        return registration;
    }
}
