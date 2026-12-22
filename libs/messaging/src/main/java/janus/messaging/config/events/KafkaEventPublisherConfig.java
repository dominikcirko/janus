package janus.messaging.config.events;

import io.apicurio.registry.resolver.config.SchemaResolverConfig;
import io.apicurio.registry.serde.protobuf.ProtobufKafkaSerializer;
import janus.events.v1.SecurityEvent;
import janus.messaging.events.publisher.EventPublisher;
import janus.messaging.events.publisher.KafkaEventPublisher;
import janus.messaging.events.registry.SecurityEventSchema;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import java.util.HashMap;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({KafkaEventPublisherProperties.class, SchemaRegistryProperties.class})
public class KafkaEventPublisherConfig {

    @Bean
    private DefaultKafkaProducerFactory<String, SecurityEvent> securityEventProducerFactory(
            KafkaEventPublisherProperties properties, SchemaRegistryProperties registryProperties) {
        var config = new HashMap<String, Object>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.bootstrapServers());
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ProtobufKafkaSerializer.class);
        config.put(ProducerConfig.ACKS_CONFIG, "all");
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        config.put(SchemaResolverConfig.REGISTRY_URL, registryProperties.url().toString());
        config.put(SchemaResolverConfig.EXPLICIT_ARTIFACT_GROUP_ID, SecurityEventSchema.GROUP_ID);
        config.put(SchemaResolverConfig.EXPLICIT_ARTIFACT_ID, SecurityEventSchema.ARTIFACT_ID);
        config.put(SchemaResolverConfig.EXPLICIT_ARTIFACT_VERSION, properties.schemaVersion());
        config.put(SchemaResolverConfig.AUTO_REGISTER_ARTIFACT, false);
        config.put(SchemaResolverConfig.FIND_LATEST_ARTIFACT, false);
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    private KafkaTemplate<String, SecurityEvent> securityEventKafkaTemplate(
            @Qualifier("securityEventProducerFactory") ProducerFactory<String, SecurityEvent> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    @Bean
    private EventPublisher eventPublisher(
            @Qualifier("securityEventKafkaTemplate") KafkaTemplate<String, SecurityEvent> kafkaTemplate,
            KafkaEventPublisherProperties properties) {
        return new KafkaEventPublisher(kafkaTemplate, properties.topic());
    }
}
