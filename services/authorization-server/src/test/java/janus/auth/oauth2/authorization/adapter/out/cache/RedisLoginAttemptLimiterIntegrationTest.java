package janus.auth.oauth2.authorization.adapter.out.cache;

import janus.auth.properties.LoginThrottleProperties;
import janus.auth.oauth2.authorization.adapter.out.cache.testhelper.RedisLoginAttemptLimiterTestConfig;
import janus.auth.oauth2.authorization.domain.exception.LoginRateLimitException;
import janus.common.config.cache.RedisCacheProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringJUnitConfig(RedisLoginAttemptLimiterTestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class RedisLoginAttemptLimiterIntegrationTest {

    private static final UUID TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String EMAIL = "user@example.com";
    private static final String NORMALIZED_EMAIL_VARIANT = "\t USER@EXAMPLE.COM \n";
    private static final String OTHER_EMAIL = "admin@example.com";
    private static final String EMAIL_HASH = "b4c9a289323b21a01c3e940f150eb9b8c542587f1abfd8f0e1cc1ffc5e475514";
    private static final String OTHER_EMAIL_HASH = "258d8dc916db8cea2cafb6c3cd0cb0246efe061421dbd83ec3a350428cabda4f";
    private static final String NAMESPACE_PREFIX = "janus-limiter-integration-";
    private static final String OTHER_NAMESPACE_SUFFIX = "-other";
    private static final String KEY_PREFIX = ":login-attempts:";
    private static final String KEY_SEPARATOR = ":";
    private static final int MAX_ATTEMPTS = 5;
    private static final int NO_ATTEMPTS = 0;
    private static final int FIRST_ATTEMPT = 1;
    private static final int SECOND_ATTEMPT = 2;
    private static final int BLOCKED_ATTEMPT = MAX_ATTEMPTS + FIRST_ATTEMPT;
    private static final int CONCURRENT_ATTEMPTS = 20;
    private static final int START_SIGNAL_COUNT = 1;
    private static final long NO_EXPIRY = -1L;
    private static final long NO_WAIT_MILLIS = 0L;
    private static final long NO_WAIT_SECONDS = 0L;
    private static final long TIMEOUT_SECONDS = 15L;
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private static final Duration SHORT_REMAINING_TTL = Duration.ofSeconds(30);
    private static final Duration SHORT_WINDOW = Duration.ofSeconds(3);
    private static final Duration EXPIRY_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redisTemplate;

    private RedisLoginAttemptLimiter limiter;
    private RedisCacheProperties cacheProperties;
    private String key;

    @Autowired
    public RedisLoginAttemptLimiterIntegrationTest(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @BeforeEach
    void setUp() {
        cacheProperties = new RedisCacheProperties(NAMESPACE_PREFIX + UUID.randomUUID(), CACHE_TTL);
        limiter = new RedisLoginAttemptLimiter(
                redisTemplate, new LoginThrottleProperties(MAX_ATTEMPTS, WINDOW), cacheProperties);
        key = cacheProperties.namespace() + KEY_PREFIX + TENANT_ID + KEY_SEPARATOR + EMAIL_HASH;
    }

    @Test
    void testWhenAttemptLimitExceeded_thenRejectAndStoreExpiringCounter() {
        exhaustLimit();

        var failure = assertThrows(LoginRateLimitException.class, () -> limiter.checkAllowed(TENANT_ID, EMAIL));

        assertEquals(Integer.toString(BLOCKED_ATTEMPT), redisTemplate.opsForValue().get(key));
        assertTrue(failure.getRetryAfterSeconds() > NO_WAIT_SECONDS);
        assertTrue(failure.getRetryAfterSeconds() <= WINDOW.toSeconds());
        assertHasExpiry(WINDOW);
    }

    @Test
    void testWhenLimiterInstancesShareRedis_thenShareTheSameAttemptBudget() {
        exhaustLimit();
        var otherLimiter = new RedisLoginAttemptLimiter(
                redisTemplate, new LoginThrottleProperties(MAX_ATTEMPTS, WINDOW), cacheProperties);

        assertThrows(LoginRateLimitException.class, () -> otherLimiter.checkAllowed(TENANT_ID, EMAIL));

        assertEquals(Integer.toString(BLOCKED_ATTEMPT), redisTemplate.opsForValue().get(key));
    }

    @Test
    void testWhenEmailCaseAndWhitespaceDiffer_thenUseTheSameRedisCounter() {
        exhaustLimit();

        assertThrows(LoginRateLimitException.class, () -> limiter.checkAllowed(TENANT_ID, NORMALIZED_EMAIL_VARIANT));

        assertEquals(Integer.toString(BLOCKED_ATTEMPT), redisTemplate.opsForValue().get(key));
    }

    @ParameterizedTest
    @MethodSource("independentCounters")
    void testWhenTenantEmailOrNamespaceDiffers_thenKeepAttemptBudgetsIndependent(
            UUID tenantId, String email, String emailHash, boolean separateNamespace) {
        exhaustLimit();
        var properties = separateNamespace
                ? new RedisCacheProperties(cacheProperties.namespace() + OTHER_NAMESPACE_SUFFIX, CACHE_TTL)
                : cacheProperties;
        var otherLimiter = new RedisLoginAttemptLimiter(
                redisTemplate, new LoginThrottleProperties(MAX_ATTEMPTS, WINDOW), properties);

        assertDoesNotThrow(() -> otherLimiter.checkAllowed(tenantId, email));

        var otherKey = properties.namespace() + KEY_PREFIX + tenantId + KEY_SEPARATOR + emailHash;
        assertEquals(Integer.toString(FIRST_ATTEMPT), redisTemplate.opsForValue().get(otherKey));
        assertEquals(Integer.toString(MAX_ATTEMPTS), redisTemplate.opsForValue().get(key));
    }

    @Test
    void testWhenExistingCounterHasNoExpiry_thenAttachWindowWithoutResettingCount() {
        redisTemplate.opsForValue().set(key, Integer.toString(FIRST_ATTEMPT));
        assertEquals(Long.valueOf(NO_EXPIRY), redisTemplate.getExpire(key, TimeUnit.MILLISECONDS));

        limiter.checkAllowed(TENANT_ID, EMAIL);

        assertEquals(Integer.toString(SECOND_ATTEMPT), redisTemplate.opsForValue().get(key));
        assertHasExpiry(WINDOW);
    }

    @Test
    void testWhenCounterAlreadyHasExpiry_thenDoNotExtendItsWindow() {
        redisTemplate.opsForValue().set(key, Integer.toString(FIRST_ATTEMPT), SHORT_REMAINING_TTL);
        var before = redisTemplate.getExpire(key, TimeUnit.MILLISECONDS);
        assertNotNull(before);
        assertTrue(before > NO_WAIT_MILLIS);

        limiter.checkAllowed(TENANT_ID, EMAIL);

        var after = redisTemplate.getExpire(key, TimeUnit.MILLISECONDS);
        assertNotNull(after);
        assertTrue(after > NO_WAIT_MILLIS);
        assertTrue(after <= before);
        assertEquals(Integer.toString(SECOND_ATTEMPT), redisTemplate.opsForValue().get(key));
    }

    @Test
    void testWhenWindowExpires_thenAcceptAttemptWithFreshCounter() {
        var shortLimiter = new RedisLoginAttemptLimiter(
                redisTemplate, new LoginThrottleProperties(FIRST_ATTEMPT, SHORT_WINDOW), cacheProperties);
        shortLimiter.checkAllowed(TENANT_ID, EMAIL);
        assertHasExpiry(SHORT_WINDOW);
        assertThrows(LoginRateLimitException.class, () -> shortLimiter.checkAllowed(TENANT_ID, EMAIL));

        await().atMost(EXPIRY_TIMEOUT).until(() -> Boolean.FALSE.equals(redisTemplate.hasKey(key)));

        assertDoesNotThrow(() -> shortLimiter.checkAllowed(TENANT_ID, EMAIL));
        assertEquals(Integer.toString(FIRST_ATTEMPT), redisTemplate.opsForValue().get(key));
        assertHasExpiry(SHORT_WINDOW);
    }

    @Test
    void testWhenAttemptsArriveConcurrently_thenAcceptOnlyTheSharedLimit() throws Exception {
        var ready = new CountDownLatch(CONCURRENT_ATTEMPTS);
        var start = new CountDownLatch(START_SIGNAL_COUNT);
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        List<Future<Boolean>> results = new ArrayList<>();
        try {
            for (int attempt = NO_ATTEMPTS; attempt < CONCURRENT_ATTEMPTS; attempt++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                    try {
                        limiter.checkAllowed(TENANT_ID, EMAIL);
                        return true;
                    } catch (LoginRateLimitException ex) {
                        assertTrue(ex.getRetryAfterSeconds() > NO_WAIT_SECONDS);
                        return false;
                    }
                }));
            }
            assertTrue(ready.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            start.countDown();

            int allowed = NO_ATTEMPTS;
            for (var result : results) {
                if (result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    allowed++;
                }
            }

            assertEquals(MAX_ATTEMPTS, allowed);
            assertEquals(Integer.toString(CONCURRENT_ATTEMPTS), redisTemplate.opsForValue().get(key));
            assertHasExpiry(WINDOW);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private void exhaustLimit() {
        for (int attempt = NO_ATTEMPTS; attempt < MAX_ATTEMPTS; attempt++) {
            limiter.checkAllowed(TENANT_ID, EMAIL);
        }
    }

    private void assertHasExpiry(Duration window) {
        var ttl = redisTemplate.getExpire(key, TimeUnit.MILLISECONDS);
        assertNotNull(ttl);
        assertTrue(ttl > NO_WAIT_MILLIS);
        assertTrue(ttl <= window.toMillis());
    }

    private static Stream<Arguments> independentCounters() {
        return Stream.of(
                Arguments.of(OTHER_TENANT_ID, EMAIL, EMAIL_HASH, false),
                Arguments.of(TENANT_ID, OTHER_EMAIL, OTHER_EMAIL_HASH, false),
                Arguments.of(TENANT_ID, EMAIL, EMAIL_HASH, true));
    }
}
