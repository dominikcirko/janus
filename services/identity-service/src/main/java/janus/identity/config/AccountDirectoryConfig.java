package janus.identity.config;

import janus.common.config.security.TokenVerifierProperties;
import janus.identity.properties.DashboardAccountProperties;
import janus.identity.user.adapter.in.web.InternalAccountDirectoryController;
import janus.identity.user.adapter.in.web.security.InternalCredentialAuthenticationFilter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DashboardAccountProperties.class)
public class AccountDirectoryConfig {

    @Bean
    private FilterRegistrationBean<InternalCredentialAuthenticationFilter> accountDirectoryAuthenticationFilter(
            TokenVerifierProperties properties) {
        var registration = new FilterRegistrationBean<>(
                new InternalCredentialAuthenticationFilter(properties.tenantIssuerServiceToken()));
        registration.setName("accountDirectoryAuthenticationFilter");
        registration.addUrlPatterns(InternalAccountDirectoryController.PATH, InternalAccountDirectoryController.SEARCH_PATH);
        return registration;
    }
}
