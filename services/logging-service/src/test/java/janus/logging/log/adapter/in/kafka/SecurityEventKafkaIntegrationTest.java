package janus.logging.log.adapter.in.kafka;

import janus.logging.log.adapter.in.kafka.testhelper.SecurityEventKafkaTestConfig;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import janus.messaging.events.publisher.EventPublisher;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static janus.logging.log.testdata.LogEntryTestDataFactory.OCCURRED_AT;
import static janus.logging.log.testdata.LogEntryTestDataFactory.OTHER_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.THIRD_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@SpringJUnitConfig(SecurityEventKafkaTestConfig.class)
@EmbeddedKafka(partitions = SecurityEventKafkaIntegrationTest.PARTITIONS,
        topics = SecurityEventKafkaIntegrationTest.TOPIC,
        bootstrapServersProperty = "janus.events.kafka.bootstrap-servers")
@TestPropertySource(properties = {
        "janus.events.kafka.topic=" + SecurityEventKafkaIntegrationTest.TOPIC,
        "janus.events.kafka.consumer-group=" + SecurityEventKafkaIntegrationTest.CONSUMER_GROUP,
        "janus.events.kafka.retry-interval=50ms",
        "janus.events.kafka.schema-version=1",
        "janus.schema.registry.url=https://registry.example.test/apis/registry/v3"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class SecurityEventKafkaIntegrationTest {

    static final String TOPIC = "logging-listener-integration";
    static final String CONSUMER_GROUP = "logging-listener-integration-group";
    static final int PARTITIONS = 1;

    private static final int PARTITION = 0;
    private static final int RETRIED_DELIVERIES = 2;
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final Duration ADMIN_TIMEOUT = Duration.ofSeconds(5);
    private static final String STORAGE_FAILURE = "Log storage unavailable";

    @Autowired
    private EmbeddedKafkaBroker broker;
    @Autowired
    private KafkaListenerEndpointRegistry listeners;
    @Autowired
    private EventPublisher publisher;

    @MockitoBean
    private LogEntryUseCase logEntriesMock;

    private MessageListenerContainer container;

    @BeforeEach
    void setUp() {
        container = listeners.getListenerContainers().iterator().next();
        ContainerTestUtils.waitForAssignment(container, PARTITIONS);
    }

    @Test
    void testWhenEventPublished_thenDecodeApicurioProtobufAndDeliverCompleteEntryToLoggingService() throws Exception {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);

        publisher.publish(event).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);

        await().atMost(TIMEOUT).untilAsserted(() -> verify(logEntriesMock).storeAndBroadcast(any()));
        awaitCommittedOffset();
        var entry = ArgumentCaptor.forClass(LogEntry.class);
        verify(logEntriesMock).storeAndBroadcast(entry.capture());
        assertEquals(TEST_EVENT_ID, entry.getValue().eventId());
        assertEquals(TEST_TENANT_ID.toString(), entry.getValue().tenantId());
        assertEquals(OCCURRED_AT, entry.getValue().occurredAt());
        assertArrayEquals(event.toByteArray(), entry.getValue().payload());
        verifyNoMoreInteractions(logEntriesMock);
    }

    @Test
    void testWhenStorageTemporarilyFails_thenRetryRecordBeforeProcessingNextEventAndCommitProgress() throws Exception {
        var failed = createSecurityEvent(OTHER_EVENT_ID, TEST_TENANT_ID);
        var next = createSecurityEvent(THIRD_EVENT_ID, TEST_TENANT_ID);
        doThrow(new DataAccessResourceFailureException(STORAGE_FAILURE)).doNothing()
                .when(logEntriesMock).storeAndBroadcast(any());

        publisher.publish(failed).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        await().atMost(TIMEOUT).untilAsserted(() -> verify(logEntriesMock, times(RETRIED_DELIVERIES))
                .storeAndBroadcast(argThat(entry -> OTHER_EVENT_ID.equals(entry.eventId()))));
        publisher.publish(next).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        await().atMost(TIMEOUT).untilAsserted(() -> verify(logEntriesMock)
                .storeAndBroadcast(argThat(entry -> THIRD_EVENT_ID.equals(entry.eventId()))));
        awaitCommittedOffset();

        var order = inOrder(logEntriesMock);
        order.verify(logEntriesMock, times(RETRIED_DELIVERIES))
                .storeAndBroadcast(argThat(entry -> OTHER_EVENT_ID.equals(entry.eventId())));
        order.verify(logEntriesMock).storeAndBroadcast(argThat(entry -> THIRD_EVENT_ID.equals(entry.eventId())));
        verifyNoMoreInteractions(logEntriesMock);
    }

    @Test
    void testWhenListenerRestarts_thenResumeCommittedOffsetAndConsumeEventsPublishedWhileStopped() throws Exception {
        var processed = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);
        publisher.publish(processed).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        await().atMost(TIMEOUT).untilAsserted(() -> verify(logEntriesMock)
                .storeAndBroadcast(argThat(entry -> TEST_EVENT_ID.equals(entry.eventId()))));
        awaitCommittedOffset();
        container.stop();
        clearInvocations(logEntriesMock);
        var missed = createSecurityEvent(OTHER_EVENT_ID, TEST_TENANT_ID);

        publisher.publish(missed).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        verifyNoInteractions(logEntriesMock);
        container.start();
        ContainerTestUtils.waitForAssignment(container, PARTITIONS);
        await().atMost(TIMEOUT).untilAsserted(() -> verify(logEntriesMock)
                .storeAndBroadcast(argThat(entry -> OTHER_EVENT_ID.equals(entry.eventId()))));
        awaitCommittedOffset();

        verifyNoMoreInteractions(logEntriesMock);
    }

    private void awaitCommittedOffset() throws Exception {
        var partition = new TopicPartition(TOPIC, PARTITION);
        try (var admin = Admin.create(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, Math.toIntExact(ADMIN_TIMEOUT.toMillis()),
                AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, Math.toIntExact(ADMIN_TIMEOUT.toMillis())))) {
            long endOffset = admin.listOffsets(Map.of(partition, OffsetSpec.latest()))
                    .partitionResult(partition).get(ADMIN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).offset();
            await().atMost(TIMEOUT).untilAsserted(() -> {
                var committed = admin.listConsumerGroupOffsets(CONSUMER_GROUP)
                        .partitionsToOffsetAndMetadata().get(ADMIN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
                assertNotNull(committed.get(partition));
                assertEquals(endOffset, committed.get(partition).offset());
            });
        }
    }
}
