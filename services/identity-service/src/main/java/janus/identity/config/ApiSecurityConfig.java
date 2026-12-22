package janus.identity.config;

import janus.common.config.security.AbstractApiSecurityConfig;
import janus.common.security.token.UserAuthorityResolver;
import janus.identity.user.application.port.out.TenantRoleLookup;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class ApiSecurityConfig extends AbstractApiSecurityConfig {

    @Bean
    private UserAuthorityResolver userAuthorityResolver(TenantRoleLookup tenantRoleLookup) {
        return (verifiedToken, userId) -> tenantRoleLookup.findActiveRole(verifiedToken.tenantId(), userId)
                .map(role -> List.<GrantedAuthority>of(new SimpleGrantedAuthority("ROLE_" + role.name())))
                .orElseGet(List::of);
    }
}
