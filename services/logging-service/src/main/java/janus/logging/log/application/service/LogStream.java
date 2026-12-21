package janus.logging.log.application.service;

import jakarta.annotation.PreDestroy;
import janus.logging.log.application.exception.LogStreamOverflowException;
import janus.logging.log.application.port.usecase.model.LogEntry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.UUID;

/**
 * Provides new log entries for admins watching their tenant's live feed.
 * Viewers receive entries from the moment they connect, without earlier history.
 */
@Slf4j
@RequiredArgsConstructor
public final class LogStream {

    private static final int STREAM_PREFETCH = 1;

    private final int bufferCapacity;
    private final Sinks.Many<LogEntry> entries = Sinks.many().multicast().directBestEffort();

    /**
     * Passes an entry to anyone watching its tenant's feed.
     * The thread calling this method does the work. Only one thread can publish at a time
     * because Reactor's sink does not accept simultaneous writes.
     */
    public synchronized void broadcast(LogEntry entry) {
        var result = entries.tryEmitNext(entry);
        if (result != Sinks.EmitResult.OK && result != Sinks.EmitResult.FAIL_ZERO_SUBSCRIBER
                && result != Sinks.EmitResult.FAIL_TERMINATED) {
            log.warn("Could not send log entry {} to live viewers: {}", entry.eventId(), result);
        }
    }

    /**
     * Returns new log entries for the requested tenant.
     * Each viewer has their own buffer for entries waiting to be sent. If it fills,
     * that viewer's feed ends with an error while other viewers continue normally.
     * The separate overflow signal ends the feed without first sending the queued entries.
     */
    public Flux<LogEntry> stream(UUID tenantId) {
        String tenant = tenantId.toString();
        return Flux.defer(() -> {
            var overflow = Sinks.<LogEntry>one();
            var buffered = entries.asFlux()
                    .filter(entry -> tenant.equals(entry.tenantId()))
                    .onBackpressureBuffer(bufferCapacity,
                            _ -> overflow.tryEmitError(new LogStreamOverflowException()))
                    .doOnComplete(overflow::tryEmitEmpty);
            return Flux.merge(STREAM_PREFETCH, buffered, overflow.asMono());
        });
    }

    @PreDestroy
    synchronized void close() {
        entries.emitComplete(Sinks.EmitFailureHandler.FAIL_FAST);
    }
}
