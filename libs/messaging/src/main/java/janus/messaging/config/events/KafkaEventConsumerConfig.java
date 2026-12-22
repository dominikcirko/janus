package janus.messaging.config.events;

import io.apicurio.registry.resolver.config.SchemaResolverConfig;
import io.apicurio.registry.serde.config.SerdeConfig;
import io.apicurio.registry.serde.protobuf.ProtobufKafkaDeserializer;
import janus.events.v1.SecurityEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
@EnableKafka
@EnableConfigurationProperties({KafkaEventConsumerProperties.class, SchemaRegistryProperties.class})
public class KafkaEventConsumerConfig {

    public static final String LISTENER_CONTAINER_FACTORY = "securityEventListenerContainerFactory";

    private static final String EARLIEST_OFFSET = "earliest";

    @Bean
    private ConsumerFactory<String, SecurityEvent> securityEventConsumerFactory(
            KafkaEventConsumerProperties properties, SchemaRegistryProperties registryProperties) {
        var config = new HashMap<String, Object>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.bootstrapServers());
        config.put(ConsumerConfig.GROUP_ID_CONFIG, properties.consumerGroup());
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, EARLIEST_OFFSET);
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        config.put(ErrorHandlingDeserializer.KEY_DESERIALIZER_CLASS, StringDeserializer.class);
        config.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, ProtobufKafkaDeserializer.class);
        config.put(SchemaResolverConfig.REGISTRY_URL, registryProperties.url().toString());
        config.put(SerdeConfig.DESERIALIZER_SPECIFIC_VALUE_RETURN_CLASS, SecurityEvent.class);
        return new DefaultKafkaConsumerFactory<>(config);
    }

    @Bean(name = LISTENER_CONTAINER_FACTORY)
    private ConcurrentKafkaListenerContainerFactory<String, SecurityEvent> securityEventListenerContainerFactory(
            @Qualifier("securityEventConsumerFactory") ConsumerFactory<String, SecurityEvent> consumerFactory,
            KafkaEventConsumerProperties properties) {
        var errorHandler = new DefaultErrorHandler(
                new FixedBackOff(properties.retryInterval().toMillis(), FixedBackOff.UNLIMITED_ATTEMPTS));
        errorHandler.setClassifications(Map.of(Exception.class, true), true);

        var factory = new ConcurrentKafkaListenerContainerFactory<String, SecurityEvent>();
        factory.setConsumerFactory(consumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setCommonErrorHandler(errorHandler);
        return factory;
    }
}
