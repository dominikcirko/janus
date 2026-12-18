package janus.common.messaging.outbox;

import java.util.concurrent.CompletableFuture;

@FunctionalInterface
public interface OutboxMessagePublisher {

    CompletableFuture<Void> publish(OutboxMessage message);
}
