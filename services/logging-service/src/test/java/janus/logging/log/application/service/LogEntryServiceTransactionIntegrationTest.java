package janus.logging.log.application.service;

import janus.logging.log.application.port.out.LogEntryRepository;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import janus.logging.log.application.service.testhelper.LogEntryTransactionTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(LogEntryTransactionTestConfig.class)
public class LogEntryServiceTransactionIntegrationTest {

    private static final String SAVE_FAILURE_MESSAGE = "Database unavailable";
    private static final String COMMIT_FAILURE_MESSAGE = "Database commit failed";

    @Autowired
    private LogEntryUseCase logEntries;
    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private LogEntryRepository repositoryMock;
    @MockitoBean
    private LogStream logStreamMock;
    @MockitoBean
    private DataSource dataSourceMock;

    private Connection connectionMock;
    private LogEntry entry;

    @BeforeEach
    void setUp() throws SQLException {
        connectionMock = mock(Connection.class);
        when(dataSourceMock.getConnection()).thenReturn(connectionMock);
        when(connectionMock.getAutoCommit()).thenReturn(true);
        entry = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
    }

    @AfterEach
    void tearDown() {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive());
        assertFalse(TransactionSynchronizationManager.hasResource(dataSourceMock));
    }

    @Test
    void testWhenNewEntryCommits_thenBroadcastAfterConnectionCommit() throws SQLException {
        logEntries.storeAndBroadcast(entry);

        var order = inOrder(repositoryMock, connectionMock, logStreamMock);
        order.verify(repositoryMock).save(entry);
        order.verify(connectionMock).commit();
        order.verify(logStreamMock).broadcast(entry);
        verify(connectionMock, never()).rollback();
    }

    @Test
    void testWhenCallerOwnsTransaction_thenWaitForItsCommitBeforeBroadcasting() throws SQLException {
        transactionTemplate.executeWithoutResult(_ -> {
            logEntries.storeAndBroadcast(entry);
            verifyNoInteractions(logStreamMock);
        });

        var order = inOrder(connectionMock, logStreamMock);
        order.verify(connectionMock).commit();
        order.verify(logStreamMock).broadcast(entry);
    }

    @Test
    void testWhenCallerRollsBack_thenNeverBroadcastSavedEntry() throws SQLException {
        transactionTemplate.executeWithoutResult(status -> {
            logEntries.storeAndBroadcast(entry);
            status.setRollbackOnly();
            verifyNoInteractions(logStreamMock);
        });

        verify(repositoryMock).save(entry);
        verify(connectionMock).rollback();
        verify(connectionMock, never()).commit();
        verifyNoInteractions(logStreamMock);
    }

    @Test
    void testWhenEventAlreadyStored_thenSkipSaveAndBroadcast() {
        when(repositoryMock.existsByEventId(TEST_EVENT_ID)).thenReturn(true);

        logEntries.storeAndBroadcast(entry);

        verify(repositoryMock, never()).save(any());
        verifyNoInteractions(logStreamMock);
    }

    @Test
    void testWhenSaveFails_thenRollBackWithoutBroadcasting() throws SQLException {
        var failure = new DataAccessResourceFailureException(SAVE_FAILURE_MESSAGE);
        doThrow(failure).when(repositoryMock).save(entry);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class, () -> logEntries.storeAndBroadcast(entry)));

        verify(connectionMock).rollback();
        verify(connectionMock, never()).commit();
        verifyNoInteractions(logStreamMock);
    }

    @Test
    void testWhenCommitFails_thenNeverBroadcastEntry() throws SQLException {
        var failure = new SQLException(COMMIT_FAILURE_MESSAGE);
        doThrow(failure).when(connectionMock).commit();

        var exception = assertThrows(RuntimeException.class, () -> logEntries.storeAndBroadcast(entry));

        assertSame(failure, NestedExceptionUtils.getMostSpecificCause(exception));
        verify(repositoryMock).save(entry);
        verifyNoInteractions(logStreamMock);
    }
}
