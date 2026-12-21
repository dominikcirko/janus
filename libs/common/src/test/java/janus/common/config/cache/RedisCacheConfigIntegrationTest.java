package janus.common.config.cache;

import janus.common.cache.TenantIssuerCache;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisKeyCommands;
import org.springframework.data.redis.connection.RedisStringCommands;
import org.springframework.data.redis.connection.SetCondition;
import org.springframework.data.redis.core.types.Expiration;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class RedisCacheConfigIntegrationTest {

    private static final String TEST_NAMESPACE = "janus-cache-test";
    private static final String OTHER_NAMESPACE = "other-janus-cache-test";
    private static final String NAMESPACE_PROPERTY_PREFIX = "janus.cache.namespace=";
    private static final String TTL_PROPERTY_PREFIX = "janus.cache.tenant-issuer-ttl=";
    private static final String TEST_NAMESPACE_PROPERTY = NAMESPACE_PROPERTY_PREFIX + TEST_NAMESPACE;
    private static final String TEST_TTL_VALUE = "250ms";
    private static final String TEST_TTL_PROPERTY = TTL_PROPERTY_PREFIX + TEST_TTL_VALUE;
    private static final Duration TEST_TTL = Duration.ofMillis(250);
    private static final Duration OTHER_TTL = Duration.ofSeconds(1);
    private static final String CACHE_KEY_TEMPLATE = "%s:" + TenantIssuerCache.NAME + "::%s";
    private static final String TEST_CACHE_KEY = CACHE_KEY_TEMPLATE.formatted(TEST_NAMESPACE, TEST_TENANT_ID);
    private static final String UNKNOWN_CACHE_NAME = "unknown-cache";
    private static final String NAMESPACE_REQUIRED_MESSAGE = "janus.cache.namespace must be configured";
    private static final String TTL_REQUIRED_MESSAGE =
            "janus.cache.tenant-issuer-ttl must be at least one millisecond";

    @Mock
    private RedisConnectionFactory connectionFactoryMock;
    @Mock
    private RedisConnection connectionMock;
    @Mock
    private RedisStringCommands stringCommandsMock;
    @Mock
    private RedisKeyCommands keyCommandsMock;
    @Mock
    private Supplier<String> lookupMock;

    private ApplicationContextRunner contextRunner;

    @BeforeEach
    void setUp() {
        contextRunner = new ApplicationContextRunner()
                .withUserConfiguration(RedisCacheConfig.class)
                .withBean(RedisConnectionFactory.class, () -> connectionFactoryMock);
    }

    @ParameterizedTest
    @MethodSource("cacheSettings")
    void testWhenIssuerLoaded_thenWriteStringWithConfiguredNamespaceAndTtl(
            String namespace, String ttlValue, Duration expectedTtl) {
        when(connectionFactoryMock.getConnection()).thenReturn(connectionMock);
        when(connectionMock.stringCommands()).thenReturn(stringCommandsMock);
        when(lookupMock.get()).thenReturn(TEST_ISSUER);

        contextRunner.withPropertyValues(NAMESPACE_PROPERTY_PREFIX + namespace, TTL_PROPERTY_PREFIX + ttlValue)
                .run(context -> {
                    var cache = context.getBean(TenantIssuerCache.class);

                    assertEquals(TEST_ISSUER, cache.getOrLoad(TEST_TENANT_ID, lookupMock));

                    var expectedKey = CACHE_KEY_TEMPLATE.formatted(namespace, TEST_TENANT_ID)
                            .getBytes(StandardCharsets.UTF_8);
                    var expirationCaptor = ArgumentCaptor.forClass(Expiration.class);
                    verify(stringCommandsMock).get(expectedKey);
                    verify(stringCommandsMock).set(aryEq(expectedKey),
                            aryEq(TEST_ISSUER.getBytes(StandardCharsets.UTF_8)),
                            eq(SetCondition.upsert()), expirationCaptor.capture());
                    assertEquals(expectedTtl.toMillis(),
                            expirationCaptor.getValue().getExpirationTimeInMilliseconds());
                    verify(lookupMock).get();
                    verifyNoMoreInteractions(stringCommandsMock, lookupMock);
                });
    }

    @Test
    void testWhenIssuerCached_thenReadStringWithoutLoadingOrRewritingExpiry() {
        when(connectionFactoryMock.getConnection()).thenReturn(connectionMock);
        when(connectionMock.stringCommands()).thenReturn(stringCommandsMock);
        when(stringCommandsMock.get(TEST_CACHE_KEY.getBytes(StandardCharsets.UTF_8)))
                .thenReturn(TEST_ISSUER.getBytes(StandardCharsets.UTF_8));

        contextRunner.withPropertyValues(TEST_NAMESPACE_PROPERTY, TEST_TTL_PROPERTY).run(context -> {
            var cache = context.getBean(TenantIssuerCache.class);

            assertEquals(TEST_ISSUER, cache.getOrLoad(TEST_TENANT_ID, lookupMock));

            verify(stringCommandsMock).get(TEST_CACHE_KEY.getBytes(StandardCharsets.UTF_8));
            verifyNoMoreInteractions(stringCommandsMock);
            verifyNoInteractions(lookupMock);
        });
    }

    @Test
    void testWhenIssuerEvicted_thenDeleteOnlyNamespacedTenantKey() {
        when(connectionFactoryMock.getConnection()).thenReturn(connectionMock);
        when(connectionMock.keyCommands()).thenReturn(keyCommandsMock);

        contextRunner.withPropertyValues(TEST_NAMESPACE_PROPERTY, TEST_TTL_PROPERTY).run(context -> {
            context.getBean(TenantIssuerCache.class).evict(TEST_TENANT_ID);

            verify(keyCommandsMock).del(TEST_CACHE_KEY.getBytes(StandardCharsets.UTF_8));
            verifyNoMoreInteractions(keyCommandsMock);
            verifyNoInteractions(stringCommandsMock);
        });
    }

    @Test
    void testWhenUnknownCacheRequested_thenDoNotCreateIt() {
        contextRunner.withPropertyValues(TEST_NAMESPACE_PROPERTY, TEST_TTL_PROPERTY).run(context -> {
            var cacheManager = context.getBean(RedisCacheManager.class);

            assertNull(cacheManager.getCache(UNKNOWN_CACHE_NAME));
            assertEquals(Set.of(TenantIssuerCache.NAME), Set.copyOf(cacheManager.getCacheNames()));
            verifyNoInteractions(connectionFactoryMock);
        });
    }

    @Test
    void testWhenNullValueCached_thenRejectBeforeCallingRedis() {
        contextRunner.withPropertyValues(TEST_NAMESPACE_PROPERTY, TEST_TTL_PROPERTY).run(context -> {
            var cache = context.getBean(RedisCacheManager.class).getCache(TenantIssuerCache.NAME);
            String tenantKey = TEST_TENANT_ID.toString();

            assertNotNull(cache);
            assertThrows(IllegalArgumentException.class, () -> cache.put(tenantKey, null));
            verifyNoInteractions(connectionFactoryMock);
        });
    }

    @ParameterizedTest
    @MethodSource("invalidProperties")
    void testWhenRequiredPropertiesMissingOrInvalid_thenFailStartup(String[] properties, String expectedMessage) {
        contextRunner.withPropertyValues(properties).run(context -> {
            var failure = context.getStartupFailure();

            assertNotNull(failure);
            var exception = assertInstanceOf(InvalidConfigurationException.class,
                    NestedExceptionUtils.getMostSpecificCause(failure));
            assertEquals(expectedMessage, exception.getMessage());
            verifyNoInteractions(connectionFactoryMock);
        });
    }

    private static Stream<Arguments> cacheSettings() {
        return Stream.of(
                Arguments.of(TEST_NAMESPACE, TEST_TTL_VALUE, TEST_TTL),
                Arguments.of(OTHER_NAMESPACE, "1s", OTHER_TTL));
    }

    private static Stream<Arguments> invalidProperties() {
        return Stream.of(
                Arguments.of(new String[]{TEST_TTL_PROPERTY}, NAMESPACE_REQUIRED_MESSAGE),
                Arguments.of(new String[]{TEST_NAMESPACE_PROPERTY}, TTL_REQUIRED_MESSAGE),
                Arguments.of(new String[]{NAMESPACE_PROPERTY_PREFIX + " ", TEST_TTL_PROPERTY},
                        NAMESPACE_REQUIRED_MESSAGE),
                Arguments.of(new String[]{TEST_NAMESPACE_PROPERTY, TTL_PROPERTY_PREFIX + "0ms"},
                        TTL_REQUIRED_MESSAGE));
    }
}
