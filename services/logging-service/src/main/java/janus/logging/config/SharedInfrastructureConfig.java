package janus.logging.config;

import janus.common.config.persistence.JpaAuditingConfig;
import janus.messaging.config.events.KafkaEventConsumerConfig;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({JpaAuditingConfig.class, KafkaEventConsumerConfig.class})
public class SharedInfrastructureConfig {
}
