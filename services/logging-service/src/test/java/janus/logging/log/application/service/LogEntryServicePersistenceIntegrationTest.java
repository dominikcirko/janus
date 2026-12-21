package janus.logging.log.application.service;

import janus.common.TenantContext;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.logging.log.adapter.out.persistence.JpaLogEntryRepository;
import janus.logging.log.adapter.out.persistence.LogEntryRepositoryAdapter;
import janus.logging.log.adapter.out.persistence.mapper.LogEntryPersistenceMapper;
import janus.logging.log.adapter.out.persistence.mapper.LogEntryPersistenceMapperImpl;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import janus.logging.log.application.service.testhelper.LogEntryPersistenceTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import reactor.core.Disposable;
import reactor.core.Disposables;

import java.util.ArrayList;
import java.util.List;

import static janus.logging.log.testdata.LogEntryTestDataFactory.OCCURRED_AT;
import static janus.logging.log.testdata.LogEntryTestDataFactory.OTHER_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.OTHER_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({LogEntryService.class, LogEntryRepositoryAdapter.class, LogEntryPersistenceMapperImpl.class,
        JpaAuditingConfig.class, LogEntryPersistenceTestConfig.class})
public class LogEntryServicePersistenceIntegrationTest {

    private static final long NO_ROWS = 0;
    private static final long SINGLE_ROW = 1;
    private static final int FIRST_PAGE = 0;
    private static final int PAGE_SIZE = 10;

    @Autowired
    private LogEntryUseCase logEntries;
    @Autowired
    private JpaLogEntryRepository repository;
    @Autowired
    private LogEntryPersistenceMapper mapper;
    @Autowired
    private LogStream logStream;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private Disposable.Composite subscriptions;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        subscriptions = Disposables.composite();
        transaction = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void tearDown() {
        subscriptions.dispose();
    }

    @Test
    void testWhenEntryCommits_thenPersistCompletePayloadAndNotifyOnlyItsTenant() {
        var ownEntries = new ArrayList<LogEntry>();
        var otherEntries = new ArrayList<LogEntry>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(ownEntries::add));
        subscriptions.add(logStream.stream(OTHER_TENANT_ID).subscribe(otherEntries::add));
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);
        var entry = createLogEntry(event);

        transaction.executeWithoutResult(_ -> {
            logEntries.storeAndBroadcast(entry);
            repository.flush();
            assertTrue(repository.existsByEventId(TEST_EVENT_ID));
            assertTrue(ownEntries.isEmpty());
        });

        assertEquals(SINGLE_ROW, repository.count());
        var stored = repository.findAll().getFirst();
        assertEquals(TEST_EVENT_ID, stored.getEventId());
        assertEquals(TEST_TENANT_ID.toString(), stored.getTenantId());
        assertEquals(OCCURRED_AT, stored.getOccurredAt());
        assertArrayEquals(event.toByteArray(), stored.getPayload());
        assertNotNull(stored.getCreatedAt());
        assertEquals(List.of(entry), ownEntries);
        assertTrue(otherEntries.isEmpty());
    }

    @Test
    void testWhenTransactionRollsBack_thenRemoveFlushedRowAndDoNotNotifyViewers() {
        var received = new ArrayList<LogEntry>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(received::add));
        var entry = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));

        transaction.executeWithoutResult(status -> {
            logEntries.storeAndBroadcast(entry);
            repository.flush();
            assertTrue(repository.existsByEventId(TEST_EVENT_ID));
            status.setRollbackOnly();
        });

        assertEquals(NO_ROWS, repository.count());
        assertTrue(received.isEmpty());
    }

    @Test
    void testWhenKafkaDeliversEventAgain_thenKeepOneRowAndOneLiveUpdate() {
        var received = new ArrayList<LogEntry>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(received::add));
        var entry = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));

        logEntries.storeAndBroadcast(entry);
        logEntries.storeAndBroadcast(entry);

        assertEquals(SINGLE_ROW, repository.count());
        assertEquals(List.of(entry), received);
    }

    @Test
    void testWhenAnotherWriteViolatesConstraint_thenRollBackNewEntryAndItsNotification() {
        var existing = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
        logEntries.storeAndBroadcast(existing);
        var received = new ArrayList<LogEntry>();
        subscriptions.add(logStream.stream(TEST_TENANT_ID).subscribe(received::add));
        var next = createLogEntry(createSecurityEvent(OTHER_EVENT_ID, TEST_TENANT_ID));

        assertThrows(DataIntegrityViolationException.class, () -> transaction.executeWithoutResult(_ -> {
            logEntries.storeAndBroadcast(next);
            repository.saveAndFlush(mapper.toEntity(existing));
        }));

        assertEquals(SINGLE_ROW, repository.count());
        assertFalse(repository.existsByEventId(OTHER_EVENT_ID));
        assertTrue(received.isEmpty());
    }

    @Test
    void testWhenOtherTenantHasStoredEntry_thenExcludeItFromHistoryAndDetailLookup() {
        var own = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
        var other = createLogEntry(createSecurityEvent(OTHER_EVENT_ID, OTHER_TENANT_ID));
        logEntries.storeAndBroadcast(own);
        logEntries.storeAndBroadcast(other);

        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            var history = logEntries.getLogs(PageRequest.of(FIRST_PAGE, PAGE_SIZE));
            assertEquals(List.of(TEST_EVENT_ID), history.stream().map(LogEntry::eventId).toList());
            assertArrayEquals(own.payload(), logEntries.getLogEntry(TEST_EVENT_ID).payload());
            assertThrows(ResourceNotFoundException.class, () -> logEntries.getLogEntry(OTHER_EVENT_ID));
            return null;
        });
    }
}
