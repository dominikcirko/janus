package janus.messaging.config.events;

import io.apicurio.registry.serde.config.SerdeConfig;
import io.apicurio.registry.serde.protobuf.ProtobufKafkaSerializer;
import janus.messaging.events.factory.SecurityEventFactory;
import janus.messaging.events.publisher.EventPublisher;
import janus.messaging.events.publisher.KafkaEventPublisher;
import janus.messaging.events.registry.SecurityEventSchema;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventPublishingConfigIntegrationTest {

    private static final String BOOTSTRAP_PROPERTY = "janus.events.kafka.bootstrap-servers";
    private static final String TOPIC_PROPERTY = "janus.events.kafka.topic";
    private static final String VERSION_PROPERTY = "janus.events.kafka.schema-version";
    private static final String REGISTRY_PROPERTY = "janus.schema.registry.url";
    private static final String APPLICATION_PROPERTY = "spring.application.name";
    private static final String APPLICATION_NAME = "test-publisher";
    private static final String BROKER = "localhost:19092";
    private static final String SCHEMA_VERSION = "7";
    private static final String REGISTRY_URL = "http://registry.example/apis/registry/v3";
    private static final String ACKNOWLEDGE_ALL = "all";
    private static final String PRODUCER_FACTORY_BEAN = "securityEventProducerFactory";
    private static final String KAFKA_TEMPLATE_BEAN = "securityEventKafkaTemplate";
    private static final String PROPERTY_SEPARATOR = "=";
    private static final List<String> REQUIRED_PROPERTIES = List.of(
            BOOTSTRAP_PROPERTY, TOPIC_PROPERTY, VERSION_PROPERTY, REGISTRY_PROPERTY, APPLICATION_PROPERTY);
    private static final String[] PROPERTIES = {
            BOOTSTRAP_PROPERTY + PROPERTY_SEPARATOR + BROKER,
            TOPIC_PROPERTY + "=janus.events",
            VERSION_PROPERTY + PROPERTY_SEPARATOR + SCHEMA_VERSION,
            REGISTRY_PROPERTY + PROPERTY_SEPARATOR + REGISTRY_URL,
            APPLICATION_PROPERTY + PROPERTY_SEPARATOR + APPLICATION_NAME
    };

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(KafkaEventPublisherConfig.class, EventFactoryConfig.class)
            .withBean(PropertySourcesPlaceholderConfigurer.class, PropertySourcesPlaceholderConfigurer::new);

    @Test
    void testWhenConfigured_thenWirePublisherWithRequiredDeliveryAndSchemaPolicies() {
        contextRunner.withPropertyValues(PROPERTIES).run(context -> {
            assertNull(context.getStartupFailure());
            assertInstanceOf(KafkaEventPublisher.class, context.getBean(EventPublisher.class));
            var factory = context.getBean(PRODUCER_FACTORY_BEAN, DefaultKafkaProducerFactory.class);
            var template = context.getBean(KAFKA_TEMPLATE_BEAN, KafkaTemplate.class);
            assertSame(factory, template.getProducerFactory());

            var config = factory.getConfigurationProperties();
            assertEquals(List.of(BROKER), config.get(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG));
            assertEquals(ACKNOWLEDGE_ALL, config.get(ProducerConfig.ACKS_CONFIG));
            assertEquals(Boolean.TRUE, config.get(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG));
            assertEquals(ProtobufKafkaSerializer.class, config.get(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG));
            assertEquals(REGISTRY_URL, config.get(SerdeConfig.REGISTRY_URL));
            assertEquals(SecurityEventSchema.GROUP_ID, config.get(SerdeConfig.EXPLICIT_ARTIFACT_GROUP_ID));
            assertEquals(SecurityEventSchema.ARTIFACT_ID, config.get(SerdeConfig.EXPLICIT_ARTIFACT_ID));
            assertEquals(SCHEMA_VERSION, config.get(SerdeConfig.EXPLICIT_ARTIFACT_VERSION));
            assertEquals(Boolean.FALSE, config.get(SerdeConfig.AUTO_REGISTER_ARTIFACT));
            assertEquals(Boolean.FALSE, config.get(SerdeConfig.FIND_LATEST_ARTIFACT));
            assertFalse(factory.transactionCapable());
            assertEquals(APPLICATION_NAME, context.getBean(SecurityEventFactory.class).create().getSourceService());
        });
    }

    @ParameterizedTest
    @FieldSource("REQUIRED_PROPERTIES")
    void testWhenRequiredSettingMissing_thenFailStartup(String missing) {
        var properties = Arrays.stream(PROPERTIES)
                .filter(value -> !value.startsWith(missing + PROPERTY_SEPARATOR)).toArray(String[]::new);

        contextRunner.withPropertyValues(properties).run(context -> {
            var failure = context.getStartupFailure();
            assertNotNull(failure);
            assertTrue(NestedExceptionUtils.getMostSpecificCause(failure).getMessage().contains(missing));
        });
    }
}
