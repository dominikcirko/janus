package janus.logging.log.adapter.in.web;

import janus.common.exceptionhandler.dto.ErrorDetails;
import janus.logging.properties.LogStreamProperties;
import janus.logging.log.adapter.in.web.dto.LogEntryResponse;
import janus.logging.log.adapter.in.web.mapper.LogEntryWebMapper;
import janus.logging.log.application.exception.LogStreamOverflowException;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Slf4j
@RestController
@RequestMapping(LogEntryController.PATH)
@RequiredArgsConstructor
public class LogEntryController {

    public static final String PATH = "/api/{version}/logs";

    private static final String LOG_EVENT = "log";
    private static final String ERROR_EVENT = "error";
    private static final int STREAM_PREFETCH = 1;

    private final LogEntryUseCase logEntries;
    private final LogEntryWebMapper mapper;
    private final LogStreamProperties streamProperties;

    @GetMapping(version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<LogEntryResponse>> getLogs(Pageable pageable) {
        var entries = logEntries.getLogs(pageable);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(mapper.toResponse(entries));
    }

    @GetMapping(value = "/stream", version = "1+", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<?>>> streamLogs() {
        Flux<ServerSentEvent<?>> entries = logEntries.streamLogs()
                .map(entry -> ServerSentEvent.builder(mapper.toResponse(entry))
                        .event(LOG_EVENT).build());
        Flux<ServerSentEvent<?>> heartbeats = Flux.interval(streamProperties.heartbeatInterval())
                .onBackpressureDrop()
                .map(_ -> ServerSentEvent.builder().comment("keepalive").build());
        var stream = Flux.merge(STREAM_PREFETCH, entries, heartbeats)
                .onErrorResume(failure -> Mono.just(streamError(failure)))
                .startWith(ServerSentEvent.builder().comment("connected").build());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.TEXT_EVENT_STREAM).body(stream);
    }

    @GetMapping(value = "/{eventId}", version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LogEntryResponse> getLogEntry(@PathVariable String eventId) {
        var entry = logEntries.getLogEntry(eventId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(mapper.toResponse(entry));
    }

    private ServerSentEvent<ErrorDetails> streamError(Throwable failure) {
        var error = ErrorDetails.builder();
        if (failure instanceof LogStreamOverflowException overflow) {
            error.errorCode(overflow.getErrorCode())
                    .message(overflow.getMessage())
                    .statusCode(overflow.getHttpStatus().value());
        } else {
            log.error("Live log feed failed", failure);
            error.errorCode("LOG_STREAM_FAILED")
                    .message("Could not continue the live log feed. Reconnect to try again.")
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
        }
        return ServerSentEvent.builder(error.build()).event(ERROR_EVENT).build();
    }
}
