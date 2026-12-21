package janus.logging.log.adapter.in.kafka.testhelper;

import io.apicurio.registry.serde.config.SerdeConfig;
import janus.logging.log.adapter.in.kafka.SecurityEventListener;
import janus.logging.log.adapter.in.kafka.mapper.SecurityEventMapperImpl;
import janus.messaging.config.events.KafkaEventConsumerConfig;
import janus.messaging.config.events.KafkaEventPublisherConfig;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;

import java.util.Map;

@TestConfiguration(proxyBeanMethods = false)
@Import({KafkaEventConsumerConfig.class, KafkaEventPublisherConfig.class,
        SecurityEventListener.class, SecurityEventMapperImpl.class})
public class SecurityEventKafkaTestConfig {

    @Bean
    private static BeanPostProcessor localSchemaResolution() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                Map<String, Object> config = Map.of(SerdeConfig.SCHEMA_RESOLVER,
                        LocalSecurityEventSchemaResolver.class.getName());
                if (bean instanceof DefaultKafkaConsumerFactory<?, ?> consumer) {
                    consumer.updateConfigs(config);
                }
                if (bean instanceof DefaultKafkaProducerFactory<?, ?> producer) {
                    producer.updateConfigs(config);
                }
                return bean;
            }
        };
    }
}
