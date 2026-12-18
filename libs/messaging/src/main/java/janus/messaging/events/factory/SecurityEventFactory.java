package janus.messaging.events.factory;

import com.google.protobuf.Timestamp;
import janus.events.v1.SecurityEvent;
import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@RequiredArgsConstructor
public final class SecurityEventFactory {

    private final String sourceService;

    public SecurityEvent.Builder create() {
        var now = Instant.now();
        return SecurityEvent.newBuilder()
                .setEventId(UUID.randomUUID().toString())
                .setOccurredAt(Timestamp.newBuilder().setSeconds(now.getEpochSecond()).setNanos(now.getNano()))
                .setSourceService(sourceService);
    }
}
