package janus.common.config.events;

import janus.common.events.factory.RequestContextFactory;
import janus.common.events.factory.SecurityEventFactory;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class EventFactoryConfig {

    @Bean
    private SecurityEventFactory securityEventFactory(@Value("${spring.application.name}") String sourceService) {
        if (sourceService.isBlank()) {
            throw new InvalidConfigurationException("spring.application.name must be configured for event publishing");
        }
        return new SecurityEventFactory(sourceService);
    }

    @Bean
    private RequestContextFactory requestContextFactory() {
        return new RequestContextFactory();
    }
}
