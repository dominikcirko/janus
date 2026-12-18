package janus.common.filters;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static janus.common.filters.AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TenantContextFilterTest {

    private static final String TEST_ENDPOINT = "/test-tenant-context";
    private static final String MISSING_TENANT_MESSAGE =
            "TenantContextFilter requires a verified tenant from the authentication filter";
    private static final String DOWNSTREAM_FAILURES_SOURCE = "downstreamFailures";
    private static final String CONCURRENT_REQUEST_FAILURE = "Concurrent requests did not reach the filter chain";
    private static final int CONCURRENT_REQUEST_COUNT = 2;
    private static final int TEST_TIMEOUT_SECONDS = 10;

    @Mock
    private HandlerExceptionResolver exceptionResolverMock;
    @Mock
    private FilterChain filterChainMock;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private TenantContextFilter filter;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest(HttpMethod.GET.name(), TEST_ENDPOINT);
        response = new MockHttpServletResponse();
        filter = new TenantContextFilter(exceptionResolverMock);
    }

    @Test
    void testWhenVerifiedTenantPresent_thenBindOnlyDuringChain() throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, createVerifiedAccessToken());
        doAnswer(_ -> {
            assertTrue(TenantContext.isBound());
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return null;
        }).when(filterChainMock).doFilter(request, response);

        filter.doFilter(request, response, filterChainMock);

        verify(filterChainMock).doFilter(request, response);
        verifyNoInteractions(exceptionResolverMock);
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenOuterTenantBound_thenUseVerifiedTenantAndRestoreOuterTenant() throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, createVerifiedAccessToken());
        doAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return null;
        }).when(filterChainMock).doFilter(request, response);

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            filter.doFilter(request, response, filterChainMock);
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });

        verify(filterChainMock).doFilter(request, response);
        verifyNoInteractions(exceptionResolverMock);
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource("invalidVerifiedTokens")
    void testWhenVerifiedTenantMissing_thenResolveAndStopChain(Object attribute) throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, attribute);
        when(exceptionResolverMock.resolveException(eq(request), eq(response), isNull(),
                any(InvalidConfigurationException.class))).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        var exceptionCaptor = ArgumentCaptor.forClass(InvalidConfigurationException.class);
        verify(exceptionResolverMock).resolveException(eq(request), eq(response), isNull(), exceptionCaptor.capture());
        assertEquals(MISSING_TENANT_MESSAGE, exceptionCaptor.getValue().getMessage());
        verifyNoInteractions(filterChainMock);
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenMissingTenantUnresolved_thenRethrowConfigurationFailure() {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> filter.doFilter(request, response, filterChainMock));

        var exceptionCaptor = ArgumentCaptor.forClass(InvalidConfigurationException.class);
        verify(exceptionResolverMock).resolveException(eq(request), eq(response), isNull(), exceptionCaptor.capture());
        assertSame(exception, exceptionCaptor.getValue());
        assertEquals(MISSING_TENANT_MESSAGE, exception.getMessage());
        verifyNoInteractions(filterChainMock);
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenVerifiedTenantMissing_thenDoNotFallBackToOuterTenant() throws Exception {
        when(exceptionResolverMock.resolveException(eq(request), eq(response), isNull(),
                any(InvalidConfigurationException.class))).thenReturn(new ModelAndView());

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            filter.doFilter(request, response, filterChainMock);
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });

        verifyNoInteractions(filterChainMock);
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource(DOWNSTREAM_FAILURES_SOURCE)
    void testWhenDownstreamThrows_thenClearTenantAndPropagateFailure(Exception failure) throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, createVerifiedAccessToken());
        doAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            throw failure;
        }).when(filterChainMock).doFilter(request, response);

        var exception = assertThrows(Exception.class, () -> filter.doFilter(request, response, filterChainMock));

        assertSame(failure, exception);
        assertFalse(TenantContext.isBound());
        verifyNoInteractions(exceptionResolverMock);
    }

    @ParameterizedTest
    @MethodSource(DOWNSTREAM_FAILURES_SOURCE)
    void testWhenDownstreamThrows_thenRestoreOuterTenant(Exception failure) throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, createVerifiedAccessToken());
        doAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            throw failure;
        }).when(filterChainMock).doFilter(request, response);

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            var exception = assertThrows(Exception.class, () -> filter.doFilter(request, response, filterChainMock));
            assertSame(failure, exception);
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });

        assertFalse(TenantContext.isBound());
        verifyNoInteractions(exceptionResolverMock);
    }

    @Test
    void testWhenRequestsShareThread_thenUseEachVerifiedTenant() throws Exception {
        var observedTenant = new AtomicReference<UUID>();
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, createVerifiedAccessToken());
        filter.doFilter(request, response,
                (_, _) -> observedTenant.set(TenantContext.currentTenantId()));
        assertEquals(TEST_TENANT_ID, observedTenant.get());
        assertFalse(TenantContext.isBound());

        var otherRequest = new MockHttpServletRequest(HttpMethod.GET.name(), TEST_ENDPOINT);
        otherRequest.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, createVerifiedAccessToken(OTHER_TENANT_ID));
        filter.doFilter(otherRequest, new MockHttpServletResponse(),
                (_, _) -> observedTenant.set(TenantContext.currentTenantId()));

        assertEquals(OTHER_TENANT_ID, observedTenant.get());
        assertFalse(TenantContext.isBound());
        verifyNoInteractions(exceptionResolverMock);
    }

    @Test
    void testWhenRequestsOverlap_thenKeepTenantsIsolated() throws Exception {
        var requestsInChain = new CyclicBarrier(CONCURRENT_REQUEST_COUNT);
        try (var executor = Executors.newFixedThreadPool(CONCURRENT_REQUEST_COUNT)) {
            var first = executor.submit(() -> processConcurrentRequest(TEST_TENANT_ID, requestsInChain));
            var second = executor.submit(() -> processConcurrentRequest(OTHER_TENANT_ID, requestsInChain));

            assertEquals(TEST_TENANT_ID, first.get(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            assertEquals(OTHER_TENANT_ID, second.get(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }

        assertFalse(TenantContext.isBound());
        verifyNoInteractions(exceptionResolverMock);
    }

    private UUID processConcurrentRequest(UUID tenantId, CyclicBarrier requestsInChain) throws Exception {
        var concurrentRequest = new MockHttpServletRequest(HttpMethod.GET.name(), TEST_ENDPOINT);
        concurrentRequest.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, createVerifiedAccessToken(tenantId));
        var observedTenant = new AtomicReference<UUID>();

        filter.doFilter(concurrentRequest, new MockHttpServletResponse(), (_, _) -> {
            try {
                requestsInChain.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new ServletException(CONCURRENT_REQUEST_FAILURE, ex);
            } catch (BrokenBarrierException | TimeoutException ex) {
                throw new ServletException(CONCURRENT_REQUEST_FAILURE, ex);
            }
            observedTenant.set(TenantContext.currentTenantId());
        });

        assertFalse(TenantContext.isBound());
        return observedTenant.get();
    }

    private static Stream<Object> invalidVerifiedTokens() {
        return Stream.of(null, "unverified-access-token", TEST_TENANT_ID, createVerifiedAccessToken(null));
    }

    private static Stream<Exception> downstreamFailures() {
        return Stream.of(new ServletException("Downstream servlet failure"),
                new IOException("Downstream I/O failure"),
                new InvalidServiceResponseException("Downstream service failure"));
    }
}
