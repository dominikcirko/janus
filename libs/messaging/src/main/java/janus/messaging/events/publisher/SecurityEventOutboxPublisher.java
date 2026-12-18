package janus.messaging.events.publisher;

import com.google.protobuf.InvalidProtocolBufferException;
import janus.messaging.events.publisher.exception.InvalidSecurityEventException;
import janus.messaging.outbox.OutboxMessage;
import janus.messaging.outbox.OutboxMessagePublisher;
import janus.messaging.outbox.exception.InvalidOutboxMessageException;
import janus.events.v1.SecurityEvent;
import lombok.RequiredArgsConstructor;

import java.util.concurrent.CompletableFuture;

@RequiredArgsConstructor
public final class SecurityEventOutboxPublisher implements OutboxMessagePublisher {

    private final EventPublisher publisher;

    @Override
    public CompletableFuture<Void> publish(OutboxMessage message) {
        if (!SecurityEvent.getDescriptor().getFullName().equals(message.type())) {
            throw new InvalidOutboxMessageException("Unsupported outbox message type: " + message.type());
        }
        try {
            var event = SecurityEvent.parseFrom(message.payload());
            if (!message.id().equals(event.getEventId())) {
                throw new InvalidOutboxMessageException("Outbox message ID does not match the security event ID");
            }
            SecurityEventValidator.validate(event);
            return publisher.publish(event);
        } catch (InvalidProtocolBufferException | InvalidSecurityEventException ex) {
            throw new InvalidOutboxMessageException("Outbox payload is not a valid security event", ex);
        }
    }
}
