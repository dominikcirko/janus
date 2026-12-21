package janus.logging.log.application.service;

import janus.logging.log.application.exception.LogStreamOverflowException;
import janus.logging.log.application.port.usecase.model.LogEntry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Subscription;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.BaseSubscriber;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static janus.logging.log.testdata.LogEntryTestDataFactory.OTHER_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.OTHER_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.THIRD_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class LogStreamTest {

    private static final int BUFFER_CAPACITY = 2;
    private static final int FIRST_EVENT = 1;
    private static final int OVERFLOW_EVENT_COUNT = 6;
    private static final int PUBLISHER_THREADS = 2;
    private static final int EVENTS_PER_PUBLISHER = 25;
    private static final int START_SIGNAL_COUNT = 1;
    private static final int SINGLE_ENTRY_DEMAND = 1;
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String EVENT_PREFIX = "stream-event-";

    private LogStream logStream;
    private Disposable.Composite subscriptions;

    @BeforeEach
    void setUp() {
        logStream = new LogStream(BUFFER_CAPACITY);
        subscriptions = Disposables.composite();
    }

    @AfterEach
    void tearDown() {
        subscriptions.dispose();
        logStream.close();
    }

    @Test
    void testWhenTenantsHaveViewers_thenDeliverEachEntryOnlyToItsTenant() {
        var firstTenantEntries = new ArrayList<LogEntry>();
        var otherTenantEntries = new ArrayList<LogEntry>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(firstTenantEntries::add));
        subscriptions.add(logStream.stream(OTHER_TENANT_ID).subscribe(otherTenantEntries::add));
        var first = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
        var other = createLogEntry(createSecurityEvent(OTHER_EVENT_ID, OTHER_TENANT_ID));

        logStream.broadcast(other);
        logStream.broadcast(first);

        assertEquals(List.of(first), firstTenantEntries);
        assertEquals(List.of(other), otherTenantEntries);
    }

    @Test
    void testWhenViewerJoins_thenReceiveOnlyEntriesPublishedAfterSubscription() {
        var earlier = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
        var later = createLogEntry(createSecurityEvent(OTHER_EVENT_ID, TEST_TENANT_ID));
        logStream.broadcast(earlier);
        var received = new ArrayList<LogEntry>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(received::add));

        logStream.broadcast(later);

        assertEquals(List.of(later), received);
    }

    @Test
    void testWhenLastViewerDisconnects_thenAllowAnotherViewerWithoutReplayingMissedEntries() {
        var firstViewerEntries = new ArrayList<LogEntry>();
        var firstViewer = logStream.stream(TEST_TENANT_ID).subscribe(firstViewerEntries::add);
        subscriptions.add(firstViewer);
        var first = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
        var missed = createLogEntry(createSecurityEvent(OTHER_EVENT_ID, TEST_TENANT_ID));
        var latest = createLogEntry(createSecurityEvent(THIRD_EVENT_ID, TEST_TENANT_ID));
        logStream.broadcast(first);
        firstViewer.dispose();
        logStream.broadcast(missed);
        var nextViewerEntries = new ArrayList<LogEntry>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(nextViewerEntries::add));

        logStream.broadcast(latest);

        assertEquals(List.of(first), firstViewerEntries);
        assertEquals(List.of(latest), nextViewerEntries);
    }

    @Test
    void testWhenViewerStopsRequesting_thenFailThatViewerWithoutWaitingForBufferDrainOrStoppingOthers() {
        var failure = new AtomicReference<Throwable>();
        var slowViewer = new BaseSubscriber<LogEntry>() {
            @Override
            protected void hookOnSubscribe(Subscription subscription) {
            }

            @Override
            protected void hookOnError(Throwable error) {
                failure.set(error);
            }
        };
        var feed = logStream.stream(TEST_TENANT_ID);
        feed.subscribe(slowViewer);
        subscriptions.add(slowViewer);
        var healthyViewerEntries = new ArrayList<LogEntry>();
        subscriptions.add(feed.subscribe(healthyViewerEntries::add));
        var incoming = IntStream.rangeClosed(FIRST_EVENT, OVERFLOW_EVENT_COUNT)
                .mapToObj(index -> createLogEntry(createSecurityEvent(EVENT_PREFIX + index, TEST_TENANT_ID)))
                .toList();

        incoming.forEach(logStream::broadcast);

        assertInstanceOf(LogStreamOverflowException.class, failure.get());
        assertEquals(incoming, healthyViewerEntries);
        var next = createLogEntry(createSecurityEvent(THIRD_EVENT_ID, TEST_TENANT_ID));
        logStream.broadcast(next);
        assertEquals(next, healthyViewerEntries.getLast());
    }

    @Test
    void testWhenFeedShutsDown_thenCompleteActiveViewers() {
        var completed = new AtomicBoolean();
        var failure = new AtomicReference<Throwable>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID)
                .subscribe(_ -> { }, failure::set, () -> completed.set(true)));

        logStream.close();

        assertTrue(completed.get());
        assertNull(failure.get());
    }

    @Test
    void testWhenAnotherTenantIsBusy_thenDoNotFillThisViewersBuffer() {
        var received = new ArrayList<LogEntry>();
        var failure = new AtomicReference<Throwable>();
        var viewer = new BaseSubscriber<LogEntry>() {
            @Override
            protected void hookOnSubscribe(Subscription subscription) {
            }

            @Override
            protected void hookOnNext(LogEntry entry) {
                received.add(entry);
            }

            @Override
            protected void hookOnError(Throwable error) {
                failure.set(error);
            }
        };
        logStream.stream(TEST_TENANT_ID).subscribe(viewer);
        subscriptions.add(viewer);
        IntStream.rangeClosed(FIRST_EVENT, OVERFLOW_EVENT_COUNT)
                .forEach(index -> logStream.broadcast(createLogEntry(createSecurityEvent(
                        EVENT_PREFIX + index, OTHER_TENANT_ID))));
        var ownEntry = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));

        viewer.request(SINGLE_ENTRY_DEMAND);
        logStream.broadcast(ownEntry);

        assertNull(failure.get());
        assertEquals(List.of(ownEntry), received);
    }

    @Test
    void testWhenPublishersRunConcurrently_thenDeliverEveryEntryOnce() throws Exception {
        var received = new CopyOnWriteArrayList<LogEntry>();
        var failure = new AtomicReference<Throwable>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(received::add, failure::set));
        var start = new CountDownLatch(START_SIGNAL_COUNT);
        var ready = new CountDownLatch(PUBLISHER_THREADS);
        try (var executor = Executors.newFixedThreadPool(PUBLISHER_THREADS)) {
            var tasks = IntStream.rangeClosed(FIRST_EVENT, PUBLISHER_THREADS)
                    .mapToObj(publisher -> executor.submit(() -> {
                        ready.countDown();
                        assertTrue(start.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
                        IntStream.rangeClosed(FIRST_EVENT, EVENTS_PER_PUBLISHER)
                                .forEach(index -> logStream.broadcast(createLogEntry(createSecurityEvent(
                                        EVENT_PREFIX + publisher + ":" + index, TEST_TENANT_ID))));
                        return null;
                    })).toList();
            assertTrue(ready.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
            start.countDown();
            for (var task : tasks) {
                task.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            }
        }

        assertNull(failure.get());
        assertEquals(PUBLISHER_THREADS * EVENTS_PER_PUBLISHER, received.size());
        assertEquals(received.size(), new HashSet<>(received.stream().map(LogEntry::eventId).toList()).size());
    }
}
