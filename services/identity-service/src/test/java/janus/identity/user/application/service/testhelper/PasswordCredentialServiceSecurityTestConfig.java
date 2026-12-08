package janus.identity.user.application.service.testhelper;

import janus.common.security.authorization.ScopeAccess;
import janus.identity.user.application.service.PasswordCredentialService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@TestConfiguration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import(PasswordCredentialService.class)
public class PasswordCredentialServiceSecurityTestConfig {

    @Bean
    private ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }
}
