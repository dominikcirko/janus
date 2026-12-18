package janus.common.filters.testhelper;

import janus.common.filters.AccessTokenAuthenticationFilter;
import janus.common.security.token.AccessTokenVerifier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.HandlerExceptionResolver;

@TestConfiguration(proxyBeanMethods = false)
public class AccessTokenAuthenticationFilterTestConfig {

    @Bean
    private FilterRegistrationBean<AccessTokenAuthenticationFilter> accessTokenAuthenticationFilter(
            AccessTokenVerifier accessTokenVerifier,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        var registration = new FilterRegistrationBean<>(
                new AccessTokenAuthenticationFilter(accessTokenVerifier, exceptionResolver));
        registration.addUrlPatterns(AccessTokenFilterTestEndpoints.PATH + "/*");
        registration.setOrder(0);
        return registration;
    }
}
