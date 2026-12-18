package janus.common.messaging.outbox;

import janus.common.messaging.outbox.exception.InvalidOutboxMessageException;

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
}
