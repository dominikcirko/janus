package janus.tenancy.config;

import janus.common.config.AbstractApiSecurityConfig;
import janus.common.security.token.UserAuthorityResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class ApiSecurityConfig extends AbstractApiSecurityConfig {

    @Bean
    private UserAuthorityResolver userAuthorityResolver() {
        // Organization roles are checked against the target organization, not granted globally.
        return (verifiedToken, userId) -> List.of();
    }
}
