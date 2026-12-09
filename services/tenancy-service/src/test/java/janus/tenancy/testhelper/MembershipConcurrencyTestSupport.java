package janus.tenancy.testhelper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

public abstract class MembershipConcurrencyTestSupport {

    private static final int TWO_CHANGES = 2;
    private static final int TIMEOUT_SECONDS = 15;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);
    private static final String BACKEND_QUERY = "SELECT pg_backend_pid()";
    private static final String BLOCKED_QUERY = "SELECT EXISTS (SELECT unnest(pg_blocking_pids(:pid)))";
    private static final String PID_PARAMETER = "pid";

    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcClient jdbc;

    protected <T> T inTransaction(Supplier<T> operation) {
        return new TransactionTemplate(transactionManager).execute(_ -> operation.get());
    }

    protected void asUser(UUID userId, Runnable change) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(userId, null, List.of()));
        SecurityContextHolder.setContext(context);
        try {
            change.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    protected List<Optional<RuntimeException>> runContendingChanges(
            Runnable lockParent, Runnable first, Runnable second) throws Exception {
        var ready = new CountDownLatch(TWO_CHANGES);
        var backends = new ConcurrentLinkedQueue<Integer>();
        var outcomes = new ArrayList<Optional<RuntimeException>>();
        var futures = new ArrayList<Future<Optional<RuntimeException>>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                var coordinator = new TransactionTemplate(transactionManager);
                coordinator.setTimeout(TIMEOUT_SECONDS);
                coordinator.executeWithoutResult(_ -> {
                    lockParent.run();
                    futures.add(executor.submit(() -> attemptChange(first, ready, backends)));
                    futures.add(executor.submit(() -> attemptChange(second, ready, backends)));
                    assertTrue(assertDoesNotThrow(() -> ready.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)));

                    // Both service calls must reach their database lock before the coordinator releases it.
                    await().atMost(LOCK_WAIT_TIMEOUT).untilAsserted(() -> {
                        for (var backend : backends) {
                            assertTrue(jdbc.sql(BLOCKED_QUERY).param(PID_PARAMETER, backend)
                                    .query(Boolean.class).single());
                        }
                    });
                });
                for (var future : futures) {
                    outcomes.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                }
                return outcomes;
            } finally {
                executor.shutdownNow();
            }
        }
    }

    private Optional<RuntimeException> attemptChange(
            Runnable change, CountDownLatch ready, ConcurrentLinkedQueue<Integer> backends) {
        try {
            var transaction = new TransactionTemplate(transactionManager);
            transaction.setTimeout(TIMEOUT_SECONDS);
            transaction.executeWithoutResult(_ -> {
                backends.add(jdbc.sql(BACKEND_QUERY).query(Integer.class).single());
                ready.countDown();
                change.run();
            });
            return Optional.empty();
        } catch (RuntimeException failure) {
            return Optional.of(failure);
        }
    }
}
