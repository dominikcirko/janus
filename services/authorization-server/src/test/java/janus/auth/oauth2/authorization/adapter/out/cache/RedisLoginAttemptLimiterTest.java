package janus.auth.oauth2.authorization.adapter.out.cache;

import janus.auth.properties.LoginThrottleProperties;
import janus.auth.oauth2.authorization.domain.exception.LoginRateLimitException;
import janus.common.config.cache.RedisCacheProperties;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class RedisLoginAttemptLimiterTest {

    private static final UUID TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String NAMESPACE = "test-cache";
    private static final String OTHER_NAMESPACE = "other-cache";
    private static final String EMAIL = "user@example.com";
    private static final String NORMALIZED_EMAIL_VARIANT = "\t USER@EXAMPLE.COM \n";
    private static final String OTHER_EMAIL = "admin@example.com";
    private static final String UNICODE_EMAIL = " UŻYTKOWNIK@EXAMPLE.COM ";
    private static final String UPPERCASE_I_EMAIL = "I@EXAMPLE.COM";
    private static final String EMAIL_HASH = "b4c9a289323b21a01c3e940f150eb9b8c542587f1abfd8f0e1cc1ffc5e475514";
    private static final String OTHER_EMAIL_HASH = "258d8dc916db8cea2cafb6c3cd0cb0246efe061421dbd83ec3a350428cabda4f";
    private static final String UNICODE_EMAIL_HASH = "09a09f09e7aa3f5b972cd4f7e3a735a04bd07600487bb21ce367049fbc877742";
    private static final String LOWERCASE_I_EMAIL_HASH = "a342c7eab5d65666ed0180a7308a34f05e0fe095238b8f4ba38c1e488315ef89";
    private static final Locale TURKISH_LOCALE = Locale.forLanguageTag("tr-TR");
    private static final String KEY_PREFIX = ":login-attempts:";
    private static final String KEY_SEPARATOR = ":";
    private static final String KEY = NAMESPACE + KEY_PREFIX + TENANT_ID + KEY_SEPARATOR + EMAIL_HASH;
    private static final String SCRIPT_PATH = "script/login-rate-limiter.lua";
    private static final String WINDOW_MILLIS_ARGUMENT = "12345";
    private static final String MAX_ATTEMPTS_ARGUMENT = "7";
    private static final String INVALID_RESULT_MESSAGE = "Login attempt limiter returned an invalid result";
    private static final String UNAVAILABLE_MESSAGE = "Login attempt limiter is unavailable";
    private static final String REDIS_FAILURE_MESSAGE = "Redis test failure";
    private static final int MAX_ATTEMPTS = 7;
    private static final long WINDOW_MILLIS = 12_345L;
    private static final long ALLOWED_RESULT = 0L;
    private static final long NEGATIVE_RESULT = -1L;
    private static final long SINGLE_MILLISECOND = 1L;
    private static final long BELOW_ONE_SECOND_MILLIS = 999L;
    private static final long ONE_SECOND_MILLIS = 1_000L;
    private static final long ABOVE_ONE_SECOND_MILLIS = 1_001L;
    private static final long BELOW_TWO_SECONDS_MILLIS = 1_999L;
    private static final long TWO_SECONDS_MILLIS = 2_000L;
    private static final long ABOVE_TWO_SECONDS_MILLIS = 2_001L;
    private static final long ONE_SECOND = 1L;
    private static final long TWO_SECONDS = 2L;
    private static final long THREE_SECONDS = 3L;
    private static final long MAX_RESULT_SECONDS = 9_223_372_036_854_776L;
    private static final Duration WINDOW = Duration.ofMillis(WINDOW_MILLIS);
    private static final Duration CACHE_TTL = Duration.ofSeconds(ONE_SECOND);

    @Mock
    private StringRedisTemplate redisTemplateMock;

    @Captor
    private ArgumentCaptor<RedisScript<Long>> scriptCaptor;

    private RedisLoginAttemptLimiter limiter;

    @BeforeEach
    void setUp() {
        limiter = new RedisLoginAttemptLimiter(redisTemplateMock,
                new LoginThrottleProperties(MAX_ATTEMPTS, WINDOW), new RedisCacheProperties(NAMESPACE, CACHE_TTL));
    }

    @Test
    void testWhenCheckingAttempt_thenExecuteLoadedLongScriptWithConfiguredArguments() throws IOException {
        when(redisTemplateMock.execute(any(), anyList(), any(), any())).thenReturn(ALLOWED_RESULT);

        limiter.checkAllowed(TENANT_ID, EMAIL);

        verify(redisTemplateMock).execute(scriptCaptor.capture(), eq(List.of(KEY)),
                eq(WINDOW_MILLIS_ARGUMENT), eq(MAX_ATTEMPTS_ARGUMENT));
        var script = scriptCaptor.getValue();
        var resource = new ClassPathResource(SCRIPT_PATH);
        assertEquals(Long.class, script.getResultType());
        assertFalse(script.getScriptAsString().isBlank());
        assertEquals(resource.getContentAsString(StandardCharsets.UTF_8), script.getScriptAsString());
        verifyNoMoreInteractions(redisTemplateMock);
    }

    @ParameterizedTest
    @MethodSource("keyInputs")
    void testWhenIdentityOrNamespaceVaries_thenUseNormalizedTenantScopedEmailKey(
            String namespace, UUID tenantId, String email, String expectedKey) {
        var scopedLimiter = new RedisLoginAttemptLimiter(redisTemplateMock,
                new LoginThrottleProperties(MAX_ATTEMPTS, WINDOW), new RedisCacheProperties(namespace, CACHE_TTL));
        when(redisTemplateMock.execute(any(), anyList(), any(), any())).thenReturn(ALLOWED_RESULT);

        scopedLimiter.checkAllowed(tenantId, email);

        verify(redisTemplateMock).execute(any(), eq(List.of(expectedKey)),
                eq(WINDOW_MILLIS_ARGUMENT), eq(MAX_ATTEMPTS_ARGUMENT));
        verifyNoMoreInteractions(redisTemplateMock);
    }

    @Test
    @ResourceLock(Resources.LOCALE)
    void testWhenDefaultLocaleIsTurkish_thenNormalizeEmailUsingRootLocale() {
        when(redisTemplateMock.execute(any(), anyList(), any(), any())).thenReturn(ALLOWED_RESULT);
        var originalLocale = Locale.getDefault();
        var originalDisplayLocale = Locale.getDefault(Locale.Category.DISPLAY);
        var originalFormatLocale = Locale.getDefault(Locale.Category.FORMAT);

        try {
            Locale.setDefault(TURKISH_LOCALE);

            limiter.checkAllowed(TENANT_ID, UPPERCASE_I_EMAIL);

            verify(redisTemplateMock).execute(any(),
                    eq(List.of(NAMESPACE + KEY_PREFIX + TENANT_ID + KEY_SEPARATOR + LOWERCASE_I_EMAIL_HASH)),
                    eq(WINDOW_MILLIS_ARGUMENT), eq(MAX_ATTEMPTS_ARGUMENT));
            verifyNoMoreInteractions(redisTemplateMock);
        } finally {
            Locale.setDefault(originalLocale);
            Locale.setDefault(Locale.Category.DISPLAY, originalDisplayLocale);
            Locale.setDefault(Locale.Category.FORMAT, originalFormatLocale);
        }
    }

    @ParameterizedTest
    @MethodSource("retryDelays")
    void testWhenRedisReturnsPositiveDelay_thenRejectAndRoundUpRetrySeconds(long retryMillis, long retrySeconds) {
        when(redisTemplateMock.execute(any(), anyList(), any(), any())).thenReturn(retryMillis);

        var failure = assertThrows(LoginRateLimitException.class, () -> limiter.checkAllowed(TENANT_ID, EMAIL));

        assertEquals(retrySeconds, failure.getRetryAfterSeconds());
        verify(redisTemplateMock).execute(any(), eq(List.of(KEY)),
                eq(WINDOW_MILLIS_ARGUMENT), eq(MAX_ATTEMPTS_ARGUMENT));
        verifyNoMoreInteractions(redisTemplateMock);
    }

    @ParameterizedTest
    @MethodSource("invalidResults")
    void testWhenRedisReturnsNullOrNegativeDelay_thenRejectInvalidServiceResponse(Long result) {
        when(redisTemplateMock.execute(any(), anyList(), any(), any())).thenReturn(result);

        var failure = assertThrows(InvalidServiceResponseException.class,
                () -> limiter.checkAllowed(TENANT_ID, EMAIL));

        assertEquals(INVALID_RESULT_MESSAGE, failure.getMessage());
        verify(redisTemplateMock).execute(any(), eq(List.of(KEY)),
                eq(WINDOW_MILLIS_ARGUMENT), eq(MAX_ATTEMPTS_ARGUMENT));
        verifyNoMoreInteractions(redisTemplateMock);
    }

    @ParameterizedTest
    @MethodSource("redisFailures")
    void testWhenRedisAccessFails_thenTranslateToInvalidServiceResponse(DataAccessException redisFailure) {
        when(redisTemplateMock.execute(any(), anyList(), any(), any())).thenThrow(redisFailure);

        var failure = assertThrows(InvalidServiceResponseException.class,
                () -> limiter.checkAllowed(TENANT_ID, EMAIL));

        assertEquals(UNAVAILABLE_MESSAGE, failure.getMessage());
        verify(redisTemplateMock).execute(any(), eq(List.of(KEY)),
                eq(WINDOW_MILLIS_ARGUMENT), eq(MAX_ATTEMPTS_ARGUMENT));
        verifyNoMoreInteractions(redisTemplateMock);
    }

    private static Stream<Arguments> keyInputs() {
        return Stream.of(
                Arguments.of(NAMESPACE, TENANT_ID, EMAIL, KEY),
                Arguments.of(NAMESPACE, TENANT_ID, NORMALIZED_EMAIL_VARIANT, KEY),
                Arguments.of(NAMESPACE, OTHER_TENANT_ID, EMAIL,
                        NAMESPACE + KEY_PREFIX + OTHER_TENANT_ID + KEY_SEPARATOR + EMAIL_HASH),
                Arguments.of(NAMESPACE, TENANT_ID, OTHER_EMAIL,
                        NAMESPACE + KEY_PREFIX + TENANT_ID + KEY_SEPARATOR + OTHER_EMAIL_HASH),
                Arguments.of(OTHER_NAMESPACE, TENANT_ID, EMAIL,
                        OTHER_NAMESPACE + KEY_PREFIX + TENANT_ID + KEY_SEPARATOR + EMAIL_HASH),
                Arguments.of(NAMESPACE, TENANT_ID, UNICODE_EMAIL,
                        NAMESPACE + KEY_PREFIX + TENANT_ID + KEY_SEPARATOR + UNICODE_EMAIL_HASH));
    }

    private static Stream<Arguments> retryDelays() {
        return Stream.of(
                Arguments.of(SINGLE_MILLISECOND, ONE_SECOND),
                Arguments.of(BELOW_ONE_SECOND_MILLIS, ONE_SECOND),
                Arguments.of(ONE_SECOND_MILLIS, ONE_SECOND),
                Arguments.of(ABOVE_ONE_SECOND_MILLIS, TWO_SECONDS),
                Arguments.of(BELOW_TWO_SECONDS_MILLIS, TWO_SECONDS),
                Arguments.of(TWO_SECONDS_MILLIS, TWO_SECONDS),
                Arguments.of(ABOVE_TWO_SECONDS_MILLIS, THREE_SECONDS),
                Arguments.of(Long.MAX_VALUE, MAX_RESULT_SECONDS));
    }

    private static Stream<Long> invalidResults() {
        return Stream.of(null, NEGATIVE_RESULT, Long.MIN_VALUE);
    }

    private static Stream<DataAccessException> redisFailures() {
        return Stream.of(new RedisConnectionFailureException(REDIS_FAILURE_MESSAGE),
                new QueryTimeoutException(REDIS_FAILURE_MESSAGE));
    }
}
