package janus.auth.config;

import janus.common.config.events.EventFactoryConfig;
import janus.common.config.events.KafkaEventPublisherConfig;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration(proxyBeanMethods = false)
@Import({KafkaEventPublisherConfig.class, EventFactoryConfig.class})
public class EventPublishingConfig {

    private static final int PUBLISHER_THREADS = 1;

    // Keep this worker separate from Spring MVC's application executor.
    @Bean(defaultCandidate = false)
    private ThreadPoolTaskExecutor loginEventExecutor(
            @Value("${janus.events.publish-queue-capacity}") int queueCapacity) {
        if (queueCapacity <= 0) {
            throw new InvalidConfigurationException("janus.events.publish-queue-capacity must be positive");
        }

        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(PUBLISHER_THREADS);
        executor.setMaxPoolSize(PUBLISHER_THREADS);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix("login-event-publisher-");
        return executor;
    }
}
