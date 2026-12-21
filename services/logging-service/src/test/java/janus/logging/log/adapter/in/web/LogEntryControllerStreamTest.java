package janus.logging.log.adapter.in.web;

import janus.common.exceptionhandler.dto.ErrorDetails;
import janus.logging.config.LogStreamProperties;
import janus.logging.log.adapter.in.web.dto.LogEntryResponse;
import janus.logging.log.adapter.in.web.mapper.LogEntryWebMapper;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import janus.logging.log.application.service.LogStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.reactivestreams.Subscription;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class LogEntryControllerStreamTest {

    private static final int BUFFER_CAPACITY = 2;
    private static final int INITIAL_COMMENT_DEMAND = 1;
    private static final int ERROR_DEMAND = 1;
    private static final int HEARTBEAT_FRAME_COUNT = 2;
    private static final int OVERFLOW_FRAME_COUNT = 2;
    private static final int FIRST_EVENT = 1;
    private static final int OVERFLOW_EVENT_COUNT = 10;
    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(1);
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String LOG_EVENT = "log";
    private static final String ERROR_EVENT = "error";
    private static final String OVERFLOW_CODE = "LOG_STREAM_OVERFLOW";
    private static final String CONNECTED_COMMENT = "connected";
    private static final String HEARTBEAT_COMMENT = "keepalive";
    private static final String EVENT_PREFIX = "live-event-";

    @Mock
    private LogEntryUseCase logEntriesMock;

    private LogEntryController controller;
    private Disposable.Composite subscriptions;

    @BeforeEach
    void setUp() {
        controller = new LogEntryController(logEntriesMock, Mappers.getMapper(LogEntryWebMapper.class),
                new LogStreamProperties(BUFFER_CAPACITY, HEARTBEAT_INTERVAL));
        subscriptions = Disposables.composite();
    }

    @AfterEach
    void tearDown() {
        subscriptions.dispose();
    }

    @Test
    void testWhenNoLogsArrive_thenSendHeartbeatAndCancelUpstreamWhenViewerStops() {
        var cancelled = new AtomicBoolean();
        when(logEntriesMock.streamLogs()).thenReturn(Flux.<LogEntry>never()
                .doOnCancel(() -> cancelled.set(true)));

        var body = controller.streamLogs().getBody();
        assertNotNull(body);
        var frames = body.take(HEARTBEAT_FRAME_COUNT).collectList().block(TIMEOUT);

        assertNotNull(frames);
        assertEquals(HEARTBEAT_FRAME_COUNT, frames.size());
        assertEquals(CONNECTED_COMMENT, frames.getFirst().comment());
        assertEquals(HEARTBEAT_COMMENT, frames.getLast().comment());
        frames.forEach(frame -> assertNull(frame.data()));
        assertTrue(cancelled.get());
    }

    @Test
    void testWhenViewerBufferOverflows_thenDiscardBacklogSendErrorAndCompleteOnlyThatViewer() {
        var feed = new LogStream(BUFFER_CAPACITY);
        when(logEntriesMock.streamLogs()).thenReturn(feed.stream(TEST_TENANT_ID));
        var slowFrames = new ArrayList<ServerSentEvent<?>>();
        var slowCompleted = new AtomicBoolean();
        var failure = new AtomicReference<Throwable>();
        var slowViewer = new BaseSubscriber<ServerSentEvent<?>>() {
            @Override
            protected void hookOnSubscribe(Subscription subscription) {
                request(INITIAL_COMMENT_DEMAND);
            }

            @Override
            protected void hookOnNext(ServerSentEvent<?> frame) {
                slowFrames.add(frame);
            }

            @Override
            protected void hookOnError(Throwable error) {
                failure.set(error);
            }

            @Override
            protected void hookOnComplete() {
                slowCompleted.set(true);
            }
        };
        var slowBody = controller.streamLogs().getBody();
        assertNotNull(slowBody);
        slowBody.subscribe(slowViewer);
        subscriptions.add(slowViewer);
        var healthyFrames = new CopyOnWriteArrayList<ServerSentEvent<?>>();
        var healthyBody = controller.streamLogs().getBody();
        assertNotNull(healthyBody);
        subscriptions.add(healthyBody.subscribe(healthyFrames::add, failure::set));
        var incoming = IntStream.rangeClosed(FIRST_EVENT, OVERFLOW_EVENT_COUNT)
                .mapToObj(index -> createLogEntry(createSecurityEvent(EVENT_PREFIX + index, TEST_TENANT_ID)))
                .toList();

        incoming.forEach(feed::broadcast);
        slowViewer.request(ERROR_DEMAND);

        assertEquals(OVERFLOW_FRAME_COUNT, slowFrames.size());
        assertEquals(CONNECTED_COMMENT, slowFrames.getFirst().comment());
        assertEquals(ERROR_EVENT, slowFrames.getLast().event());
        var error = assertInstanceOf(ErrorDetails.class, slowFrames.getLast().data());
        assertEquals(OVERFLOW_CODE, error.errorCode());
        assertTrue(slowCompleted.get());
        assertNull(failure.get());
        assertEquals(incoming.stream().map(entry -> entry.eventId()).toList(), healthyFrames.stream()
                .filter(frame -> LOG_EVENT.equals(frame.event()))
                .map(frame -> assertInstanceOf(LogEntryResponse.class, frame.data()).eventId()).toList());
    }
}
