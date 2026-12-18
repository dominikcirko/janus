package janus.common.events.publisher;

import com.google.protobuf.InvalidProtocolBufferException;
import janus.common.events.publisher.exception.InvalidSecurityEventException;
import janus.common.messaging.outbox.OutboxMessage;
import janus.common.messaging.outbox.OutboxMessagePublisher;
import janus.common.messaging.outbox.exception.InvalidOutboxMessageException;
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
