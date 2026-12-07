package janus.common.cache;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.concurrent.ConcurrentMapCache;

import java.util.function.Supplier;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TenantIssuerCacheIntegrationTest {

    private static final String TEST_CACHE_KEY = TEST_TENANT_ID.toString();
    private static final String OTHER_CACHE_KEY = OTHER_TENANT_ID.toString();
    private static final String OTHER_ISSUER = "https://other-tenant.example.com";
    private static final String UPDATED_ISSUER = "https://updated-tenant.example.com";
    private static final int LOOKUP_ATTEMPTS_BEFORE_CACHED = 2;

    @Mock
    private Supplier<String> lookupMock;
    @Mock
    private Supplier<String> otherLookupMock;

    private ConcurrentMapCache cache;
    private TenantIssuerCache tenantIssuerCache;

    @BeforeEach
    void setUp() {
        cache = new ConcurrentMapCache(TenantIssuerCache.NAME);
        tenantIssuerCache = new TenantIssuerCache(cache);
    }

    @Test
    void testWhenTenantEvicted_thenReloadItsIssuerAndKeepOtherTenantCached() {
        cache.put(TEST_CACHE_KEY, TEST_ISSUER);
        cache.put(OTHER_CACHE_KEY, OTHER_ISSUER);
        when(lookupMock.get()).thenReturn(UPDATED_ISSUER);

        tenantIssuerCache.evict(TEST_TENANT_ID);

        assertNull(cache.get(TEST_CACHE_KEY));
        assertEquals(OTHER_ISSUER, cache.get(OTHER_CACHE_KEY, String.class));
        assertEquals(UPDATED_ISSUER, tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock));
        assertEquals(UPDATED_ISSUER, tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock));
        assertEquals(UPDATED_ISSUER, cache.get(TEST_CACHE_KEY, String.class));
        assertEquals(OTHER_ISSUER, tenantIssuerCache.getOrLoad(OTHER_TENANT_ID, otherLookupMock));
        verify(lookupMock).get();
        verifyNoInteractions(otherLookupMock);
    }

    @Test
    void testWhenLoaderFails_thenLeaveMissUncachedAndRetrySuccessfully() {
        var failure = new InvalidServiceResponseException("Issuer service unavailable");
        when(lookupMock.get()).thenThrow(failure).thenReturn(TEST_ISSUER);

        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock));

        assertSame(failure, exception);
        assertNull(cache.get(TEST_CACHE_KEY));
        assertEquals(TEST_ISSUER, tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock));
        assertEquals(TEST_ISSUER, tenantIssuerCache.getOrLoad(TEST_TENANT_ID, lookupMock));
        assertEquals(TEST_ISSUER, cache.get(TEST_CACHE_KEY, String.class));
        verify(lookupMock, times(LOOKUP_ATTEMPTS_BEFORE_CACHED)).get();
    }
}
