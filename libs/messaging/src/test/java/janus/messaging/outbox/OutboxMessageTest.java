package janus.messaging.outbox;

import janus.messaging.outbox.exception.InvalidOutboxMessageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutboxMessageTest {

    private static final String MESSAGE_ID = "outbox-message";
    private static final String MESSAGE_TYPE = "example.event";
    private static final String IDENTIFIER_CHARACTER = "a";
    private static final int MAX_IDENTIFIER_LENGTH = 255;
    private static final int TOO_LONG_IDENTIFIER_LENGTH = 256;
    private static final int FIRST_BYTE = 0;
    private static final byte CHANGED_BYTE = 42;
    private static final byte[] PAYLOAD = "event payload".getBytes(StandardCharsets.UTF_8);
    private static final byte[] EMPTY_PAYLOAD = {};
    private static final List<String> INVALID_IDENTIFIERS = Arrays.asList(
            null, "", " \t\n", IDENTIFIER_CHARACTER.repeat(TOO_LONG_IDENTIFIER_LENGTH));

    @ParameterizedTest
    @FieldSource("INVALID_IDENTIFIERS")
    void testWhenIdInvalid_thenRejectMessage(String id) {
        var exception = assertThrows(InvalidOutboxMessageException.class,
                () -> new OutboxMessage(id, MESSAGE_TYPE, PAYLOAD));

        assertTrue(exception.getMessage().contains("ID"));
    }

    @ParameterizedTest
    @FieldSource("INVALID_IDENTIFIERS")
    void testWhenTypeInvalid_thenRejectMessage(String type) {
        var exception = assertThrows(InvalidOutboxMessageException.class,
                () -> new OutboxMessage(MESSAGE_ID, type, PAYLOAD));

        assertTrue(exception.getMessage().contains("type"));
    }

    @Test
    void testWhenIdentifiersAtMaximumLength_thenAcceptMessage() {
        var identifier = IDENTIFIER_CHARACTER.repeat(MAX_IDENTIFIER_LENGTH);

        var message = new OutboxMessage(identifier, identifier, PAYLOAD);

        assertEquals(identifier, message.id());
        assertEquals(identifier, message.type());
        assertArrayEquals(PAYLOAD, message.payload());
    }

    @Test
    void testWhenPayloadMissing_thenRejectMessage() {
        assertThrows(InvalidOutboxMessageException.class,
                () -> new OutboxMessage(MESSAGE_ID, MESSAGE_TYPE, null));
    }

    @Test
    void testWhenPayloadEmpty_thenPreserveIt() {
        var message = new OutboxMessage(MESSAGE_ID, MESSAGE_TYPE, EMPTY_PAYLOAD);

        assertArrayEquals(EMPTY_PAYLOAD, message.payload());
    }

    @Test
    void testWhenCallerChangesOriginalPayload_thenStoredPayloadUnchanged() {
        var payload = PAYLOAD.clone();
        var message = new OutboxMessage(MESSAGE_ID, MESSAGE_TYPE, payload);

        payload[FIRST_BYTE] = CHANGED_BYTE;

        assertArrayEquals(PAYLOAD, message.payload());
    }

    @Test
    void testWhenCallerChangesReturnedPayload_thenStoredPayloadUnchanged() {
        var message = new OutboxMessage(MESSAGE_ID, MESSAGE_TYPE, PAYLOAD);

        message.payload()[FIRST_BYTE] = CHANGED_BYTE;

        assertArrayEquals(PAYLOAD, message.payload());
    }
}
