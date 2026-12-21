package janus.common.config.persistence;

import janus.common.JanusAuditorAware;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing
public class JpaAuditingConfig {

    @Bean
    private AuditorAware<String> janusAuditorAware() {
        return new JanusAuditorAware();
    }
}
