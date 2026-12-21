package janus.logging.log.application.service.testhelper;

import janus.common.security.authorization.ScopeAccess;
import janus.logging.log.application.service.LogEntryService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@TestConfiguration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import(LogEntryService.class)
public class LogEntrySecurityTestConfig {

    @Bean
    private ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }
}
