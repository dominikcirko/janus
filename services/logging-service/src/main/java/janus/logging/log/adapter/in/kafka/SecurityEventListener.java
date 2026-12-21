package janus.logging.log.adapter.in.kafka;

import janus.events.v1.SecurityEvent;
import janus.logging.log.adapter.in.kafka.mapper.SecurityEventMapper;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.messaging.config.events.KafkaEventConsumerConfig;
import janus.messaging.events.publisher.SecurityEventValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SecurityEventListener {

    private final LogEntryUseCase logEntries;
    private final SecurityEventMapper mapper;

    @KafkaListener(topics = "${janus.events.kafka.topic}",
            containerFactory = KafkaEventConsumerConfig.LISTENER_CONTAINER_FACTORY)
    void consume(SecurityEvent event) {
        SecurityEventValidator.validate(event);
        logEntries.storeAndBroadcast(mapper.toLogEntry(event));
    }
}
