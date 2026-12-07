package janus.common.filters.testhelper;

import janus.common.filters.AccessTokenAuthenticationFilter;
import janus.common.filters.TenantContextFilter;
import janus.common.security.token.AccessTokenVerifier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.HandlerExceptionResolver;

@TestConfiguration(proxyBeanMethods = false)
public class TenantContextFilterTestConfig {

    private static final String PROTECTED_PATH = TenantContextFilterTestEndpoints.PATH + "/*";
    private static final String HANDLER_EXCEPTION_RESOLVER = "handlerExceptionResolver";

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
