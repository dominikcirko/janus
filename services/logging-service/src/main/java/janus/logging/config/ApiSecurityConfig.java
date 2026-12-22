package janus.logging.config;

import janus.common.config.security.AbstractApiSecurityConfig;
import janus.common.security.token.UserAuthorityResolver;
import janus.common.tenancy.TenantRoleClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.client.RestClient;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class ApiSecurityConfig extends AbstractApiSecurityConfig {

    @Bean
    private UserAuthorityResolver userAuthorityResolver(
            @Qualifier("tenancyServiceRestClient") RestClient restClient) {
        var tenantRoles = new TenantRoleClient(restClient);
        return (verifiedToken, userId) -> tenantRoles.findActiveRole(verifiedToken.tenantId(), userId)
                .map(role -> List.<GrantedAuthority>of(new SimpleGrantedAuthority("ROLE_" + role.name())))
                .orElseGet(List::of);
    }
}
