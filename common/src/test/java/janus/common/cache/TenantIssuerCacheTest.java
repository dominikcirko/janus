package janus.common.cache;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.serializer.SerializationException;

import java.util.function.Supplier;
import java.util.stream.Stream;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TenantIssuerCacheTest {

    private static final String TEST_CACHE_KEY = TEST_TENANT_ID.toString();
    private static final String CACHE_FAILURES_SOURCE = "cacheFailures";
    private static final String LOADER_FAILURES_SOURCE = "loaderFailures";
    private static final String CACHE_UNAVAILABLE_MESSAGE = "Cache unavailable";

    @Mock
    private Cache cacheMock;
    @Mock
    private Supplier<String> lookupMock;

    private TenantIssuerCache tenantIssuerCache;

    @BeforeEach
    void setUp() {
        tenantIssuerCache = new TenantIssuerCache(cacheMock);
    }

    @Test
    void testWhenIssuerCached_thenReturnItWithoutCallingLoaderOrWritingCache() {
        when(cacheMock.get(TEST_CACHE_KEY, String.class)).thenReturn(TEST_ISSUER);

        var result = tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock);

        assertEquals(TEST_ISSUER, result);
        verify(cacheMock).get(TEST_CACHE_KEY, String.class);
        verifyNoMoreInteractions(cacheMock);
        verifyNoInteractions(lookupMock);
    }

    @Test
    void testWhenCacheMiss_thenLoadAndCacheIssuer() {
        when(lookupMock.get()).thenReturn(TEST_ISSUER);

        var result = tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock);

        assertEquals(TEST_ISSUER, result);
        var order = inOrder(cacheMock, lookupMock);
        order.verify(cacheMock).get(TEST_CACHE_KEY, String.class);
        order.verify(lookupMock).get();
        order.verify(cacheMock).put(TEST_CACHE_KEY, TEST_ISSUER);
        verifyNoMoreInteractions(cacheMock, lookupMock);
    }

    @ParameterizedTest
    @MethodSource(CACHE_FAILURES_SOURCE)
    void testWhenCacheReadFails_thenUseLoaderWithoutFurtherCacheAccess(RuntimeException failure) {
        when(cacheMock.get(TEST_CACHE_KEY, String.class)).thenThrow(failure);
        when(lookupMock.get()).thenReturn(TEST_ISSUER);

        var result = tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock);

        assertEquals(TEST_ISSUER, result);
        verify(cacheMock).get(TEST_CACHE_KEY, String.class);
        verify(lookupMock).get();
        verifyNoMoreInteractions(cacheMock, lookupMock);
    }

    @ParameterizedTest
    @MethodSource(CACHE_FAILURES_SOURCE)
    void testWhenCacheWriteFails_thenReturnLoadedIssuer(RuntimeException failure) {
        when(lookupMock.get()).thenReturn(TEST_ISSUER);
        doThrow(failure).when(cacheMock).put(TEST_CACHE_KEY, TEST_ISSUER);

        var result = tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock);

        assertEquals(TEST_ISSUER, result);
        verify(cacheMock).get(TEST_CACHE_KEY, String.class);
        verify(lookupMock).get();
        verify(cacheMock).put(TEST_CACHE_KEY, TEST_ISSUER);
        verifyNoMoreInteractions(cacheMock, lookupMock);
    }

    @ParameterizedTest
    @MethodSource(LOADER_FAILURES_SOURCE)
    void testWhenLoaderFailsOnMiss_thenPropagateWithoutCaching(RuntimeException failure) {
        when(lookupMock.get()).thenThrow(failure);

        var exception = assertThrows(RuntimeException.class,
                () -> tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock));

        assertSame(failure, exception);
        verify(cacheMock).get(TEST_CACHE_KEY, String.class);
        verify(lookupMock).get();
        verifyNoMoreInteractions(cacheMock, lookupMock);
    }

    @ParameterizedTest
    @MethodSource(LOADER_FAILURES_SOURCE)
    void testWhenLoaderFailsAfterCacheReadFailure_thenPropagateFailure(RuntimeException failure) {
        when(cacheMock.get(TEST_CACHE_KEY, String.class))
                .thenThrow(new DataAccessResourceFailureException(CACHE_UNAVAILABLE_MESSAGE));
        when(lookupMock.get()).thenThrow(failure);

        var exception = assertThrows(RuntimeException.class,
                () -> tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock));

        assertSame(failure, exception);
        verify(cacheMock).get(TEST_CACHE_KEY, String.class);
        verify(lookupMock).get();
        verifyNoMoreInteractions(cacheMock, lookupMock);
    }

    @Test
    void testWhenTenantInvalidated_thenEvictOnlyItsKey() {
        tenantIssuerCache.evict(TEST_TENANT_ID);

        verify(cacheMock).evict(TEST_CACHE_KEY);
        verifyNoMoreInteractions(cacheMock);
        verifyNoInteractions(lookupMock);
    }

    @ParameterizedTest
    @MethodSource(CACHE_FAILURES_SOURCE)
    void testWhenEvictionFails_thenDoNotPropagateCacheFailure(RuntimeException failure) {
        doThrow(failure).when(cacheMock).evict(TEST_CACHE_KEY);

        tenantIssuerCache.evict(TEST_TENANT_ID);

        verify(cacheMock).evict(TEST_CACHE_KEY);
        verifyNoMoreInteractions(cacheMock);
        verifyNoInteractions(lookupMock);
    }

    private static Stream<RuntimeException> cacheFailures() {
        return Stream.of(new DataAccessResourceFailureException(CACHE_UNAVAILABLE_MESSAGE),
                new SerializationException("Invalid issuer cache data"));
    }

    private static Stream<RuntimeException> loaderFailures() {
        return Stream.of(new InvalidAccessTokenException("Unknown token tenant"),
                new InvalidServiceResponseException("Issuer service unavailable"));
    }
}
