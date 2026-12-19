package janus.logging.config;

import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.TokenVerifierConfig;
import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.messaging.config.events.KafkaEventConsumerConfig;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({JpaAuditingConfig.class, KafkaEventConsumerConfig.class, TokenVerifierConfig.class,
        ApiVersioningConfig.class, ExceptionHandlingConfig.class})
public class SharedInfrastructureConfig {
}
