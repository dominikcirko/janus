package janus.identity.user.adapter.in.web.security.testhelper;

import janus.identity.user.adapter.in.web.InternalAuthenticationController;
import janus.identity.user.adapter.in.web.InternalRegistrationController;
import janus.identity.user.adapter.in.web.security.InternalCredentialAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
public class InternalCredentialAuthenticationFilterTestConfig {

    @Bean
    private FilterRegistrationBean<InternalCredentialAuthenticationFilter> internalCredentialAuthenticationFilter(
            @Value("${janus.security.credential-verification-service-token}") String serviceToken) {
        var registration = new FilterRegistrationBean<>(new InternalCredentialAuthenticationFilter(serviceToken));
        registration.addUrlPatterns(InternalAuthenticationController.PATH, InternalRegistrationController.PATH);
        return registration;
    }
}
