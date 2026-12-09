package janus.auth.oauth2.client.application.service.testhelper;

import janus.auth.oauth2.client.application.service.RegisteredClientService;
import janus.common.security.authorization.ScopeAccess;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@TestConfiguration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import(RegisteredClientService.class)
public class RegisteredClientServiceSecurityTestConfig {

    @Bean
    private ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }
}
