package janus.auth.config;

import janus.messaging.config.events.EventFactoryConfig;
import janus.messaging.config.events.KafkaEventPublisherConfig;
import janus.messaging.config.outbox.OutboxConfig;
import janus.messaging.events.publisher.EventPublisher;
import janus.messaging.events.publisher.SecurityEventOutboxPublisher;
import janus.messaging.outbox.OutboxMessagePublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({KafkaEventPublisherConfig.class, EventFactoryConfig.class, OutboxConfig.class})
public class EventPublishingConfig {

    @Bean
    private OutboxMessagePublisher outboxMessagePublisher(EventPublisher publisher) {
        return new SecurityEventOutboxPublisher(publisher);
    }
}
