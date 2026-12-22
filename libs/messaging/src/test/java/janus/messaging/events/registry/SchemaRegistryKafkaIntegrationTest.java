package janus.messaging.events.registry;

import com.google.protobuf.Message;
import io.apicurio.registry.serde.config.SerdeConfig;
import io.apicurio.registry.serde.protobuf.ProtobufKafkaDeserializer;
import janus.events.v1.SecurityEvent;
import janus.events.v1.SecurityEventProto;
import janus.messaging.config.events.KafkaEventPublisherConfig;
import janus.messaging.config.events.SchemaRegistryClientConfig;
import janus.messaging.events.publisher.EventPublisher;
import janus.messaging.events.publisher.KafkaEventPublisher;
import janus.messaging.events.publisher.exception.EventPublishingException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static janus.messaging.events.testdata.SecurityEventTestDataFactory.OTHER_EVENT_ID;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.TENANT_ID;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.createSecurityEvent;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Testcontainers
@SpringJUnitConfig({KafkaEventPublisherConfig.class, SchemaRegistryClientConfig.class})
class SchemaRegistryKafkaIntegrationTest {

    private static final String KAFKA_IMAGE = "apache/kafka:4.2.2";
    private static final String REGISTRY_IMAGE = "apicurio/apicurio-registry:3.3.7";
    private static final String REGISTRY_URL_TEMPLATE = "http://%s:%d/apis/registry/v3";
    private static final String REGISTRY_READY_PATH = "/health/ready";
    private static final String TOPIC = "messaging-integration-events";
    private static final String SCHEMA_VERSION = "1";
    private static final String MISSING_VERSION = "unregistered-version";
    private static final String CONSUMER_GROUP_PREFIX = "messaging-integration-";
    private static final String TENANT_KEY = "tenant:" + TENANT_ID;
    private static final String EARLIEST_OFFSET = "earliest";
    private static final int REGISTRY_PORT = 8080;
    private static final int MANAGEMENT_PORT = 9000;
    private static final int PARTITIONS = 1;
    private static final short REPLICAS = 1;
    private static final int ONE_RECORD = 1;
    private static final long WAIT_SECONDS = 30;
    private static final Duration STARTUP_TIMEOUT = Duration.ofMinutes(2);
    private static final Duration CONSUMER_TIMEOUT = Duration.ofSeconds(WAIT_SECONDS);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(200);

    @Container
    private static final KafkaContainer KAFKA = new KafkaContainer(KAFKA_IMAGE)
            .withStartupTimeout(STARTUP_TIMEOUT);
    @Container
    private static final GenericContainer<?> REGISTRY = new GenericContainer<>(DockerImageName.parse(REGISTRY_IMAGE))
            .withExposedPorts(REGISTRY_PORT, MANAGEMENT_PORT)
            .waitingFor(Wait.forHttp(REGISTRY_READY_PATH).forPort(MANAGEMENT_PORT)
                    .forStatusCode(HttpStatus.OK.value()))
            .withStartupTimeout(STARTUP_TIMEOUT);

    private final EventPublisher publisher;
    private final RestClient registryClient;
    private final DefaultKafkaProducerFactory<String, SecurityEvent> producerFactory;

    @Autowired
    SchemaRegistryKafkaIntegrationTest(EventPublisher publisher,
                                      @Qualifier("schemaRegistryRestClient") RestClient registryClient,
                                      @Qualifier("securityEventProducerFactory")
                                      DefaultKafkaProducerFactory<String, SecurityEvent> producerFactory) {
        this.publisher = publisher;
        this.registryClient = registryClient;
        this.producerFactory = producerFactory;
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("janus.events.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("janus.events.kafka.topic", () -> TOPIC);
        registry.add("janus.events.kafka.schema-version", () -> SCHEMA_VERSION);
        registry.add("janus.schema.registry.url", SchemaRegistryKafkaIntegrationTest::registryUrl);
    }

    @BeforeAll
    static void createTopic() throws Exception {
        try (var admin = Admin.create(Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(TOPIC, PARTITIONS, REPLICAS)))
                    .all().get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @BeforeEach
    void registerSchemas() {
        new ApicurioProtobufSchemaRegistrar(registryClient)
                .register(SecurityEventSchema.GROUP_ID, SecurityEventProto.getDescriptor());
    }

    @Test
    void testWhenSchemaRegistered_thenDeliverAndDecodeOriginalEventThroughKafka() throws Exception {
        var properties = new HashMap<String, Object>();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, CONSUMER_GROUP_PREFIX + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, EARLIEST_OFFSET);
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ProtobufKafkaDeserializer.class);
        properties.put(SerdeConfig.REGISTRY_URL, registryUrl());
        var event = createSecurityEvent();

        try (var consumer = new KafkaConsumer<String, Message>(properties)) {
            consumer.subscribe(List.of(TOPIC));

            publisher.publish(event).get(WAIT_SECONDS, TimeUnit.SECONDS);

            var received = new ArrayList<ConsumerRecord<String, Message>>();
            await().pollInSameThread().atMost(CONSUMER_TIMEOUT).until(() -> {
                consumer.poll(POLL_INTERVAL).forEach(received::add);
                return !received.isEmpty();
            });
            assertEquals(ONE_RECORD, received.size());
            var receivedRecord = received.getFirst();
            assertEquals(TENANT_KEY, receivedRecord.key());
            assertEquals(event, SecurityEvent.parseFrom(receivedRecord.value().toByteArray()));
        }
    }

    @Test
    void testWhenConfiguredSchemaVersionMissing_thenFailPublicationInsteadOfRegisteringIt() {
        var properties = new HashMap<>(producerFactory.getConfigurationProperties());
        properties.put(SerdeConfig.EXPLICIT_ARTIFACT_VERSION, MISSING_VERSION);
        var isolatedFactory = new DefaultKafkaProducerFactory<String, SecurityEvent>(properties);
        var template = new KafkaTemplate<>(isolatedFactory);
        var isolatedPublisher = new KafkaEventPublisher(template, TOPIC);
        var event = createSecurityEvent().toBuilder().setEventId(OTHER_EVENT_ID).build();

        try {
            var failure = assertThrows(ExecutionException.class,
                    () -> isolatedPublisher.publish(event).get(WAIT_SECONDS, TimeUnit.SECONDS));

            assertInstanceOf(EventPublishingException.class, failure.getCause());
        } finally {
            template.destroy();
            isolatedFactory.destroy();
        }
    }

    private static String registryUrl() {
        return REGISTRY_URL_TEMPLATE.formatted(REGISTRY.getHost(), REGISTRY.getMappedPort(REGISTRY_PORT));
    }
}
