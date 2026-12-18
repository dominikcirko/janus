package janus.auth.config;

import janus.common.config.events.EventFactoryConfig;
import janus.common.config.events.KafkaEventPublisherConfig;
import janus.common.config.outbox.OutboxConfig;
import janus.common.events.publisher.EventPublisher;
import janus.common.events.publisher.SecurityEventOutboxPublisher;
import janus.common.messaging.outbox.OutboxMessagePublisher;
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
