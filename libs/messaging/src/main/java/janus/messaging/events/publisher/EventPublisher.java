package janus.messaging.events.publisher;

import janus.events.v1.SecurityEvent;

import java.util.concurrent.CompletableFuture;

@FunctionalInterface
public interface EventPublisher {
    CompletableFuture<Void> publish(SecurityEvent event);
}
