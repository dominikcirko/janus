package janus.tenancy.tenant.adapter.out.cache;

import janus.common.cache.TenantIssuerCache;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.tenancy.tenant.adapter.out.cache.testhelper.RedisTenantIssuerCacheInvalidatorTestConfig;
import janus.tenancy.tenant.application.port.out.TenantIssuerCacheInvalidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(RedisTenantIssuerCacheInvalidatorTestConfig.class)
@MockitoBean(types = {TenantIssuerCache.class, DataSource.class})
public class RedisTenantIssuerCacheInvalidatorIntegrationTest {

    private static final UUID TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String CALLER_FAILURE_MESSAGE = "Caller transaction failed";
    private static final String CALLBACK_FAILURE_MESSAGE = "Unexpected eviction failure";

    private final TenantIssuerCacheInvalidator invalidator;
    private final TransactionTemplate transactionTemplate;
    private final TenantIssuerCache issuerCacheMock;
    private final DataSource dataSourceMock;

    private Connection connectionMock;

    @Autowired
    public RedisTenantIssuerCacheInvalidatorIntegrationTest(TenantIssuerCacheInvalidator invalidator,
            TransactionTemplate transactionTemplate, TenantIssuerCache issuerCacheMock, DataSource dataSourceMock) {
        this.invalidator = invalidator;
        this.transactionTemplate = transactionTemplate;
        this.issuerCacheMock = issuerCacheMock;
        this.dataSourceMock = dataSourceMock;
    }

    @BeforeEach
    void setUp() throws SQLException {
        connectionMock = mock(Connection.class);
        when(dataSourceMock.getConnection()).thenReturn(connectionMock);
        when(connectionMock.getAutoCommit()).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive());
        assertFalse(TransactionSynchronizationManager.hasResource(dataSourceMock));
    }

    @Test
    void testWhenNoCallerTransaction_thenRejectBeforeAcquiringConnectionOrEvicting() {
        assertThrows(IllegalTransactionStateException.class, () -> invalidator.invalidate(TENANT_ID));

        verifyNoInteractions(dataSourceMock, connectionMock, issuerCacheMock);
    }

    @Test
    void testWhenCallerCommits_thenEvictOnlyAfterConnectionCommit() throws SQLException {
        transactionTemplate.executeWithoutResult(status -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());

            invalidator.invalidate(TENANT_ID);

            verifyNoInteractions(issuerCacheMock);
            assertDoesNotThrow(() -> verify(connectionMock, never()).commit());
            assertDoesNotThrow(() -> verify(connectionMock, never()).rollback());
        });

        var order = inOrder(connectionMock, issuerCacheMock);
        order.verify(connectionMock).commit();
        order.verify(issuerCacheMock).evict(TENANT_ID);
        verify(connectionMock, never()).rollback();
        verify(dataSourceMock).getConnection();
        verifyNoMoreInteractions(issuerCacheMock);
    }

    @Test
    void testWhenCallerMarksRollbackOnly_thenRollbackWithoutEviction() throws SQLException {
        transactionTemplate.executeWithoutResult(status -> {
            invalidator.invalidate(TENANT_ID);
            status.setRollbackOnly();

            verifyNoInteractions(issuerCacheMock);
        });

        verify(connectionMock).rollback();
        verify(connectionMock, never()).commit();
        verifyNoInteractions(issuerCacheMock);
    }

    @Test
    void testWhenCallerThrows_thenPropagateAndRollbackWithoutEviction() throws SQLException {
        var callerFailure = new InvalidRequestException(CALLER_FAILURE_MESSAGE);

        var failure = assertThrows(InvalidRequestException.class,
                () -> transactionTemplate.executeWithoutResult(status -> {
                    invalidator.invalidate(TENANT_ID);
                    throw callerFailure;
                }));

        assertSame(callerFailure, failure);
        verify(connectionMock).rollback();
        verify(connectionMock, never()).commit();
        verifyNoInteractions(issuerCacheMock);
    }

    @Test
    void testWhenMultipleTenantsInvalidatedInCallerTransaction_thenEvictBothAfterSingleCommit() throws SQLException {
        transactionTemplate.executeWithoutResult(status -> {
            invalidator.invalidate(TENANT_ID);
            invalidator.invalidate(OTHER_TENANT_ID);

            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            verifyNoInteractions(issuerCacheMock);
        });

        var order = inOrder(connectionMock, issuerCacheMock);
        order.verify(connectionMock).commit();
        order.verify(issuerCacheMock).evict(TENANT_ID);
        order.verify(issuerCacheMock).evict(OTHER_TENANT_ID);
        verify(connectionMock, never()).rollback();
        verify(dataSourceMock).getConnection();
        verifyNoMoreInteractions(issuerCacheMock);
    }

    @Test
    void testWhenAfterCommitEvictionFails_thenPropagateAfterCommitWithoutRollback() throws SQLException {
        var callbackFailure = new IllegalStateException(CALLBACK_FAILURE_MESSAGE);
        doThrow(callbackFailure).when(issuerCacheMock).evict(TENANT_ID);

        var failure = assertThrows(IllegalStateException.class,
                () -> transactionTemplate.executeWithoutResult(status -> {
                    invalidator.invalidate(TENANT_ID);
                    verifyNoInteractions(issuerCacheMock);
                }));

        assertSame(callbackFailure, failure);
        var order = inOrder(connectionMock, issuerCacheMock);
        order.verify(connectionMock).commit();
        order.verify(issuerCacheMock).evict(TENANT_ID);
        verify(connectionMock, never()).rollback();
        verifyNoMoreInteractions(issuerCacheMock);
    }
}
