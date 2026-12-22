package janus.messaging.outbox;

import janus.messaging.outbox.exception.InvalidOutboxMessageException;
import org.jspecify.annotations.NonNull;

import java.util.Arrays;
import java.util.Objects;

public record OutboxMessage(String id, String type, byte[] payload) {

    private static final int MAX_IDENTIFIER_LENGTH = 255;

    public OutboxMessage {
        if (id == null || id.isBlank() || id.length() > MAX_IDENTIFIER_LENGTH) {
            throw new InvalidOutboxMessageException("Outbox message ID must contain between 1 and 255 characters");
        }
        if (type == null || type.isBlank() || type.length() > MAX_IDENTIFIER_LENGTH) {
            throw new InvalidOutboxMessageException("Outbox message type must contain between 1 and 255 characters");
        }
        if (payload == null) {
            throw new InvalidOutboxMessageException("Outbox message payload is required");
        }
        payload = payload.clone();
    }

    @Override
    public byte[] payload() {
        return payload.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof OutboxMessage message
                && id.equals(message.id)
                && type.equals(message.type)
                && Arrays.equals(payload, message.payload);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, type, Arrays.hashCode(payload));
    }

    @Override
    public @NonNull String toString() {
        return "OutboxMessage[id=" + id + ", type=" + type + ", payload=" + Arrays.toString(payload) + "]";
    }
}
