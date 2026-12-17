package janus.common.events.publisher;

import janus.common.events.publisher.exception.EventPublishingException;
import janus.events.v1.SecurityEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.core.KafkaOperations;

import java.util.concurrent.CompletableFuture;

@RequiredArgsConstructor
public final class KafkaEventPublisher {

    private static final String PUBLISH_FAILURE_MESSAGE = "Could not publish security event";

    private final KafkaOperations<String, SecurityEvent> kafka;
    private final String topic;

    /**
     * Completes when Kafka acknowledges the event. Callers must observe failures;
     * pending sends do not survive an application restart.
     */
    public CompletableFuture<Void> publish(SecurityEvent event) {
        SecurityEventValidator.validate(event);
        // valid event always has either tenant or org id
        String key = event.hasTenantId() ?
                "tenant:" + event.getTenantId() :
                "organization:" + event.getOrganizationId();
        try {
            return kafka.send(topic, key, event).handle((_, failure) -> {
                if (failure != null) {
                    throw new EventPublishingException(PUBLISH_FAILURE_MESSAGE, failure);
                }
                return null;
            });
        } catch (RuntimeException ex) {
            return CompletableFuture.failedFuture(new EventPublishingException(PUBLISH_FAILURE_MESSAGE, ex));
        }
    }
}
