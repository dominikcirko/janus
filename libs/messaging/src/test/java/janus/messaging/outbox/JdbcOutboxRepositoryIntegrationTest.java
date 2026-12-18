package janus.messaging.outbox;

import jakarta.persistence.EntityManager;
import janus.messaging.outbox.exception.OutboxPersistenceException;
import janus.messaging.outbox.testhelper.OutboxPersistenceTestConfig;
import janus.messaging.outbox.testhelper.OutboxTransactionEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringJUnitConfig(OutboxPersistenceTestConfig.class)
class JdbcOutboxRepositoryIntegrationTest {

    private static final String MESSAGE_ID = "first-message";
    private static final String OTHER_MESSAGE_ID = "second-message";
    private static final String MESSAGE_TYPE = "example.event";
    private static final String FAILURE_MESSAGE = "Transaction failed";
    private static final String ID_PARAMETER = "id";
    private static final String ATTEMPTS_PARAMETER = "attempts";
    private static final String DELETE_MESSAGES = "DELETE FROM outbox_message";
    private static final String DELETE_CHANGES = "DELETE FROM " + OutboxTransactionEntity.TABLE_NAME;
    private static final String COUNT_MESSAGES = "SELECT count(*) FROM outbox_message";
    private static final String COUNT_CHANGES = "SELECT count(*) FROM " + OutboxTransactionEntity.TABLE_NAME;
    private static final String MAKE_READY = """
            UPDATE outbox_message SET available_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE id = :id
            """;
    private static final String SET_ATTEMPTS = "UPDATE outbox_message SET failed_attempts = :attempts WHERE id = :id";
    private static final String READ_ATTEMPTS = "SELECT failed_attempts FROM outbox_message WHERE id = :id";
    private static final String READ_ERROR_TYPE = "SELECT last_error_type FROM outbox_message WHERE id = :id";
    private static final String CLAIM_RELEASED = "SELECT claim_id IS NULL FROM outbox_message WHERE id = :id";
    private static final Duration CLAIM_DURATION = Duration.ofMinutes(5);
    private static final Duration RETRY_DELAY = Duration.ofHours(1);
    private static final long NO_ROWS = 0;
    private static final long ONE_ROW = 1;
    private static final long NO_FAILURES = 0;
    private static final long ONE_FAILURE = 1;
    private static final long WAIT_SECONDS = 15;
    private static final int UPDATED_ROW = 1;
    private static final int NO_UPDATED_ROWS = 0;
    private static final int WORKERS = 2;
    private static final int ONE_SIGNAL = 1;
    private static final byte ZERO_BYTE = 0;
    private static final byte INVALID_UTF8_BYTE = -1;
    private static final byte[] PAYLOAD = {ZERO_BYTE, Byte.MIN_VALUE, Byte.MAX_VALUE, INVALID_UTF8_BYTE};
    private static final OutboxMessage MESSAGE = new OutboxMessage(MESSAGE_ID, MESSAGE_TYPE, PAYLOAD);
    private static final OutboxMessage OTHER_MESSAGE = new OutboxMessage(OTHER_MESSAGE_ID, MESSAGE_TYPE, PAYLOAD);

    private final OutboxRepository repository;
    private final JdbcClient jdbc;
    private final EntityManager entityManager;
    private final TransactionTemplate transactions;

    @Autowired
    JdbcOutboxRepositoryIntegrationTest(OutboxRepository repository, JdbcClient jdbc, EntityManager entityManager,
                                       PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        transactions = new TransactionTemplate(transactionManager);
    }

    @BeforeEach
    void setUp() {
        jdbc.sql(DELETE_MESSAGES).update();
        jdbc.sql(DELETE_CHANGES).update();
    }

    @Test
    void testWhenTransactionCommits_thenPersistJpaChangeAndOutboxMessageTogether() {
        transactions.executeWithoutResult(_ -> {
            entityManager.persist(new OutboxTransactionEntity(UUID.randomUUID()));
            entityManager.flush();
            repository.saveForPublishing(MESSAGE);
        });

        assertEquals(ONE_ROW, jdbc.sql(COUNT_CHANGES).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(COUNT_MESSAGES).query(Long.class).single());
        var claim = repository.claim(CLAIM_DURATION).orElseThrow();
        assertEquals(MESSAGE_ID, claim.message().id());
        assertEquals(MESSAGE_TYPE, claim.message().type());
        assertArrayEquals(PAYLOAD, claim.message().payload());
        assertEquals(NO_FAILURES, claim.failedAttempts());
    }

    @Test
    void testWhenTransactionRollsBack_thenDiscardJpaChangeAndOutboxMessageTogether() {
        var failure = new IllegalStateException(FAILURE_MESSAGE);

        var exception = assertThrows(IllegalStateException.class, () -> transactions.executeWithoutResult(_ -> {
            entityManager.persist(new OutboxTransactionEntity(UUID.randomUUID()));
            entityManager.flush();
            repository.saveForPublishing(MESSAGE);
            throw failure;
        }));

        assertSame(failure, exception);
        assertEquals(NO_ROWS, jdbc.sql(COUNT_CHANGES).query(Long.class).single());
        assertEquals(NO_ROWS, jdbc.sql(COUNT_MESSAGES).query(Long.class).single());
    }

    @Test
    void testWhenDuplicateMessageCannotBeStored_thenRollBackJpaChangeAndKeepOriginalMessage() {
        repository.saveForPublishing(MESSAGE);

        var exception = assertThrows(OutboxPersistenceException.class,
                () -> transactions.executeWithoutResult(_ -> {
                    entityManager.persist(new OutboxTransactionEntity(UUID.randomUUID()));
                    entityManager.flush();
                    repository.saveForPublishing(MESSAGE);
                }));

        assertInstanceOf(DataAccessException.class, exception.getCause());
        assertEquals(NO_ROWS, jdbc.sql(COUNT_CHANGES).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(COUNT_MESSAGES).query(Long.class).single());
        assertArrayEquals(PAYLOAD, repository.claim(CLAIM_DURATION).orElseThrow().message().payload());
    }

    @Test
    void testWhenNoMessageReady_thenReturnNoClaim() {
        assertEquals(Optional.empty(), repository.claim(CLAIM_DURATION));
    }

    @Test
    void testWhenMessageAlreadyClaimed_thenExcludeItUntilReservationExpires() {
        repository.saveForPublishing(MESSAGE);
        var original = repository.claim(CLAIM_DURATION).orElseThrow();

        assertTrue(repository.claim(CLAIM_DURATION).isEmpty());
        jdbc.sql(MAKE_READY).param(ID_PARAMETER, MESSAGE_ID).update();
        var replacement = repository.claim(CLAIM_DURATION).orElseThrow();

        assertEquals(MESSAGE_ID, replacement.message().id());
        assertNotEquals(original.claimId(), replacement.claimId());
        assertEquals(NO_UPDATED_ROWS, repository.deletePublished(original));
        assertEquals(NO_UPDATED_ROWS, repository.recordFailure(original, RETRY_DELAY,
                new IllegalStateException(FAILURE_MESSAGE), true));
        assertEquals(NO_FAILURES, jdbc.sql(READ_ATTEMPTS).param(ID_PARAMETER, MESSAGE_ID).query(Long.class).single());
        assertEquals(UPDATED_ROW, repository.deletePublished(replacement));
        assertEquals(NO_UPDATED_ROWS, repository.deletePublished(replacement));
    }

    @Test
    void testWhenDeliveryFails_thenRetainPayloadAndDelayNextClaim() {
        repository.saveForPublishing(MESSAGE);
        var claim = repository.claim(CLAIM_DURATION).orElseThrow();
        var failure = new IllegalStateException(FAILURE_MESSAGE);

        assertEquals(UPDATED_ROW, repository.recordFailure(claim, RETRY_DELAY, failure, false));

        assertTrue(jdbc.sql(CLAIM_RELEASED).param(ID_PARAMETER, MESSAGE_ID).query(Boolean.class).single());
        assertEquals(failure.getClass().getName(),
                jdbc.sql(READ_ERROR_TYPE).param(ID_PARAMETER, MESSAGE_ID).query(String.class).single());
        assertTrue(repository.claim(CLAIM_DURATION).isEmpty());
        jdbc.sql(MAKE_READY).param(ID_PARAMETER, MESSAGE_ID).update();
        var retry = repository.claim(CLAIM_DURATION).orElseThrow();
        assertEquals(ONE_FAILURE, retry.failedAttempts());
        assertNotEquals(claim.claimId(), retry.claimId());
        assertArrayEquals(PAYLOAD, retry.message().payload());
    }

    @Test
    void testWhenMessageBlocked_thenRetainItWithoutClaimingAgain() {
        repository.saveForPublishing(MESSAGE);
        var claim = repository.claim(CLAIM_DURATION).orElseThrow();

        assertEquals(UPDATED_ROW, repository.recordFailure(claim, Duration.ZERO,
                new IllegalStateException(FAILURE_MESSAGE), true));
        jdbc.sql(MAKE_READY).param(ID_PARAMETER, MESSAGE_ID).update();

        assertTrue(repository.claim(CLAIM_DURATION).isEmpty());
        assertEquals(ONE_ROW, jdbc.sql(COUNT_MESSAGES).query(Long.class).single());
    }

    @Test
    void testWhenFailureCountAtMaximum_thenKeepItWithoutOverflow() {
        repository.saveForPublishing(MESSAGE);
        jdbc.sql(SET_ATTEMPTS).param(ID_PARAMETER, MESSAGE_ID).param(ATTEMPTS_PARAMETER, Long.MAX_VALUE).update();
        var claim = repository.claim(CLAIM_DURATION).orElseThrow();

        assertEquals(UPDATED_ROW,
                repository.recordFailure(claim, RETRY_DELAY, new IllegalStateException(FAILURE_MESSAGE), false));

        assertEquals(Long.MAX_VALUE,
                jdbc.sql(READ_ATTEMPTS).param(ID_PARAMETER, MESSAGE_ID).query(Long.class).single());
        assertTrue(jdbc.sql(CLAIM_RELEASED).param(ID_PARAMETER, MESSAGE_ID).query(Boolean.class).single());
    }

    @Test
    void testWhenWorkersClaimConcurrently_thenSkipLockedRowsAndReserveDifferentMessages() throws Exception {
        repository.saveForPublishing(MESSAGE);
        repository.saveForPublishing(OTHER_MESSAGE);
        var ready = new CountDownLatch(WORKERS);
        var start = new CountDownLatch(ONE_SIGNAL);
        var claimed = new CountDownLatch(WORKERS);

        try (var executor = Executors.newFixedThreadPool(WORKERS)) {
            var first = executor.submit(() -> claimWithHeldTransaction(ready, start, claimed));
            var second = executor.submit(() -> claimWithHeldTransaction(ready, start, claimed));
            try {
                assertTrue(ready.await(WAIT_SECONDS, TimeUnit.SECONDS));
                start.countDown();
                var firstClaim = first.get(WAIT_SECONDS, TimeUnit.SECONDS);
                var secondClaim = second.get(WAIT_SECONDS, TimeUnit.SECONDS);

                assertNotEquals(firstClaim.claimId(), secondClaim.claimId());
                assertEquals(Set.of(MESSAGE_ID, OTHER_MESSAGE_ID),
                        Set.of(firstClaim.message().id(), secondClaim.message().id()));
                assertTrue(repository.claim(CLAIM_DURATION).isEmpty());
            } finally {
                start.countDown();
                first.cancel(true);
                second.cancel(true);
            }
        }
    }

    private OutboxClaim claimWithHeldTransaction(CountDownLatch ready, CountDownLatch start, CountDownLatch claimed)
            throws InterruptedException {
        ready.countDown();
        assertTrue(start.await(WAIT_SECONDS, TimeUnit.SECONDS));
        return transactions.execute(_ -> {
            var claim = repository.claim(CLAIM_DURATION).orElseThrow();
            claimed.countDown();
            try {
                assertTrue(claimed.await(WAIT_SECONDS, TimeUnit.SECONDS));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(FAILURE_MESSAGE, ex);
            }
            return claim;
        });
    }
}
