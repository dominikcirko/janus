package janus.messaging.outbox;

import janus.messaging.config.outbox.OutboxProperties;
import janus.messaging.outbox.exception.InvalidOutboxMessageException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@RequiredArgsConstructor
public final class OutboxRelay {

    private static final int JITTER_DIVISOR = 2;
    private static final long MIN_RETRY_MILLIS = 1;

    private final OutboxRepository repository;
    private final OutboxMessagePublisher publisher;
    private final OutboxProperties properties;

    @Scheduled(fixedDelayString = "${janus.outbox.poll-interval}", scheduler = "outboxTaskScheduler")
    void publishPending() {
        try {
            for (int processed = 0; processed < properties.batchSize() && !Thread.currentThread().isInterrupted();
                 processed++) {
                var claimed = repository.claim(properties.claimDuration());
                if (claimed.isEmpty()) {
                    return;
                }
                publish(claimed.get());
            }
        } catch (RuntimeException ex) {
            log.error("Outbox relay failed", ex);
        }
    }

    private void publish(OutboxClaim claimed) {
        try {
            publisher.publish(claimed.message()).get(properties.publishTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return;
        } catch (ExecutionException | TimeoutException | RuntimeException ex) {
            recordFailure(claimed, unwrap(ex));
            return;
        }
        if (repository.deletePublished(claimed) == 0) {
            log.warn("Outbox message {} is no longer claimed by this relay", claimed.message().id());
        }
    }

    private void recordFailure(OutboxClaim claimed, Throwable failure) {
        boolean blocked = failure instanceof InvalidOutboxMessageException;
        var delay = blocked ? Duration.ZERO : retryDelay(claimed.failedAttempts());
        if (repository.recordFailure(claimed, delay, failure, blocked) == 0) {
            log.warn("Outbox message {} is no longer claimed by this relay", claimed.message().id());
            return;
        }
        if (blocked) {
            log.error("Outbox message {} requires a fix before retrying", claimed.message().id(), failure);
        } else {
            log.warn("Outbox message {} will be retried after {}", claimed.message().id(), delay, failure);
        }
    }

    private Duration retryDelay(long failedAttempts) {
        long initialMillis = properties.initialRetryDelay().toMillis();
        long maxMillis = properties.maxRetryDelay().toMillis();
        long delayMillis = (long) Math.min((double) maxMillis,
                initialMillis * Math.pow(properties.retryMultiplier(), (double) failedAttempts));
        if (delayMillis <= MIN_RETRY_MILLIS) {
            return Duration.ofMillis(MIN_RETRY_MILLIS);
        }
        long minimumMillis = Math.max(MIN_RETRY_MILLIS, delayMillis / JITTER_DIVISOR);
        return Duration.ofMillis(ThreadLocalRandom.current().nextLong(minimumMillis, delayMillis));
    }

    private static Throwable unwrap(Throwable failure) {
        while ((failure instanceof CompletionException || failure instanceof ExecutionException)
                && failure.getCause() != null) {
            failure = failure.getCause();
        }
        return failure;
    }
}
