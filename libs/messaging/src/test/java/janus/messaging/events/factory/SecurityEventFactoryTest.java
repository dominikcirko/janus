package janus.messaging.events.factory;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class SecurityEventFactoryTest {

    private static final String SOURCE_SERVICE = "test-publisher";
    private static final Instant NOW = Instant.parse("2026-12-18T12:00:00.123456789Z");

    @Test
    void testWhenEventsCreatedAtSameInstant_thenGiveEachUniqueIdAndPreserveTimestampPrecision() {
        var factory = new SecurityEventFactory(SOURCE_SERVICE);

        try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(NOW);

            var first = factory.create().build();
            var second = factory.create().build();

            assertNotEquals(UUID.fromString(first.getEventId()), UUID.fromString(second.getEventId()));
            assertEquals(SOURCE_SERVICE, first.getSourceService());
            assertEquals(SOURCE_SERVICE, second.getSourceService());
            assertEquals(NOW.getEpochSecond(), first.getOccurredAt().getSeconds());
            assertEquals(NOW.getNano(), first.getOccurredAt().getNanos());
            assertEquals(first.getOccurredAt(), second.getOccurredAt());
        }
    }
}
