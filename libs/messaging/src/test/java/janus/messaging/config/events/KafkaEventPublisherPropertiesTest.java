package janus.messaging.config.events;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KafkaEventPublisherPropertiesTest {

    private static final String BROKER = "localhost:19092";
    private static final String OTHER_BROKER = "localhost:29092";
    private static final String TOPIC = "janus.events";
    private static final String SCHEMA_VERSION = "1";
    private static final List<String> MISSING_TEXT = Arrays.asList(null, "", " \t");
    private static final List<List<String>> INVALID_BROKERS = Arrays.asList(
            null, List.of(), Arrays.asList(BROKER, null), List.of(BROKER, " "));

    @ParameterizedTest
    @FieldSource("INVALID_BROKERS")
    void testWhenBootstrapServersMissingOrContainInvalidEntry_thenRejectConfiguration(List<String> servers) {
        assertThrows(InvalidConfigurationException.class,
                () -> new KafkaEventPublisherProperties(servers, TOPIC, SCHEMA_VERSION));
    }

    @ParameterizedTest
    @FieldSource("MISSING_TEXT")
    void testWhenTopicMissing_thenRejectConfiguration(String topic) {
        var servers = List.of(BROKER);
        assertThrows(InvalidConfigurationException.class,
                () -> new KafkaEventPublisherProperties(servers, topic, SCHEMA_VERSION));
    }

    @ParameterizedTest
    @FieldSource("MISSING_TEXT")
    void testWhenSchemaVersionMissing_thenRejectConfiguration(String version) {
        var servers = List.of(BROKER);
        assertThrows(InvalidConfigurationException.class,
                () -> new KafkaEventPublisherProperties(servers, TOPIC, version));
    }

    @Test
    void testWhenOriginalServerListChanges_thenConfigurationRemainsUnchanged() {
        var servers = new ArrayList<>(List.of(BROKER));
        var properties = new KafkaEventPublisherProperties(servers, TOPIC, SCHEMA_VERSION);

        servers.add(OTHER_BROKER);

        assertEquals(List.of(BROKER), properties.bootstrapServers());
        var configuredServers = properties.bootstrapServers();
        assertThrows(UnsupportedOperationException.class, () -> configuredServers.add(OTHER_BROKER));
    }
}
