package janus.common.filters;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.VerifiedAccessToken;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;
import java.util.stream.Stream;

import static janus.common.filters.AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AccessTokenAuthenticationFilterTest {

    private static final String VALID_AUTHORIZATION_HEADER = "Bearer test-access-token";
    private static final String BEARER_SCHEME = "Bearer";
    private static final String BASIC_AUTHORIZATION_HEADER = "Basic credentials";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String INVALID_SIGNATURE_MESSAGE = "Invalid JWT signature";
    private static final String ISSUER_UNAVAILABLE_MESSAGE = "Issuer service unavailable";
    private static final String INVALID_SCHEME_MESSAGE = "Authorization must use the Bearer scheme";
    private static final String EMPTY_TOKEN_MESSAGE = "Bearer access token must not be empty";

    private static final String TEST_ACCESS_TOKEN = "test-access-token";

    @Mock
    private AccessTokenVerifier accessTokenVerifierMock;
    @Mock
    private HandlerExceptionResolver exceptionResolverMock;
    @Mock
    private FilterChain filterChainMock;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private VerifiedAccessToken verifiedToken;
    private AccessTokenAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/test-access-token");
        response = new MockHttpServletResponse();
        verifiedToken = createVerifiedAccessToken();
        filter = new AccessTokenAuthenticationFilter(accessTokenVerifierMock, exceptionResolverMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {VALID_AUTHORIZATION_HEADER, "bearer test-access-token",
            "bEaReR test-access-token", "Bearer   test-access-token  "})
    void testWhenBearerTokenValid_thenExposeVerifiedTokenOnlyDuringChain(String authorization) throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, authorization);
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(verifiedToken);
        doAnswer(_ -> {
            assertSame(verifiedToken, request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
            return null;
        }).when(filterChainMock).doFilter(request, response);

        filter.doFilter(request, response, filterChainMock);

        verify(accessTokenVerifierMock).verify(TEST_ACCESS_TOKEN);
        verify(filterChainMock).doFilter(request, response);
        verifyNoInteractions(exceptionResolverMock);
        assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    @ParameterizedTest
    @MethodSource("invalidAuthorizationHeaders")
    void testWhenAuthorizationInvalid_thenResolveAndStopBeforeVerification(String authorization, String message)
            throws Exception {
        if (authorization != null) {
            request.addHeader(HttpHeaders.AUTHORIZATION, authorization);
        }
        when(exceptionResolverMock.resolveException(eq(request), eq(response), isNull(),
                any(InvalidAccessTokenException.class))).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        var exceptionCaptor = ArgumentCaptor.forClass(InvalidAccessTokenException.class);
        verify(exceptionResolverMock).resolveException(eq(request), eq(response), isNull(), exceptionCaptor.capture());
        assertEquals(message, exceptionCaptor.getValue().getMessage());
        assertEquals(BEARER_SCHEME, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
        verifyNoInteractions(accessTokenVerifierMock, filterChainMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {VALID_AUTHORIZATION_HEADER, BASIC_AUTHORIZATION_HEADER})
    void testWhenMultipleAuthorizationHeaders_thenRejectBeforeVerification(String secondHeader) throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN);
        request.addHeader(HttpHeaders.AUTHORIZATION, secondHeader);
        when(exceptionResolverMock.resolveException(eq(request), eq(response), isNull(),
                any(InvalidAccessTokenException.class))).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        var exceptionCaptor = ArgumentCaptor.forClass(InvalidAccessTokenException.class);
        verify(exceptionResolverMock).resolveException(eq(request), eq(response), isNull(), exceptionCaptor.capture());
        assertEquals("Only one Authorization header is allowed", exceptionCaptor.getValue().getMessage());
        assertEquals(BEARER_SCHEME, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
        verifyNoInteractions(accessTokenVerifierMock, filterChainMock);
    }

    @Test
    void testWhenTokenVerificationRejected_thenResolveAndStopChain() throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN);
        var failure = new InvalidAccessTokenException(INVALID_SIGNATURE_MESSAGE);
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenThrow(failure);
        when(exceptionResolverMock.resolveException(request, response, null, failure)).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        verify(exceptionResolverMock).resolveException(request, response, null, failure);
        assertEquals(BEARER_SCHEME, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
        verifyNoInteractions(filterChainMock);
    }

    @Test
    void testWhenVerificationServiceFails_thenResolveWithoutBearerChallenge() throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN);
        var failure = new InvalidServiceResponseException(ISSUER_UNAVAILABLE_MESSAGE);
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenThrow(failure);
        when(exceptionResolverMock.resolveException(request, response, null, failure)).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        verify(exceptionResolverMock).resolveException(request, response, null, failure);
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
        verifyNoInteractions(filterChainMock);
    }

    @ParameterizedTest
    @MethodSource("unresolvedFailures")
    void testWhenExceptionUnresolved_thenRethrowSameFailure(RuntimeException failure, String challenge) {
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN);
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenThrow(failure);

        var exception = assertThrows(RuntimeException.class,
                () -> filter.doFilter(request, response, filterChainMock));

        assertSame(failure, exception);
        verify(exceptionResolverMock).resolveException(request, response, null, failure);
        assertEquals(challenge, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
        verifyNoInteractions(filterChainMock);
    }

    @ParameterizedTest
    @MethodSource("downstreamFailures")
    void testWhenDownstreamThrows_thenRemoveTokenAndPropagateFailure(Exception failure) throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN);
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(verifiedToken);
        doThrow(failure).when(filterChainMock).doFilter(request, response);

        var exception = assertThrows(Exception.class, () -> filter.doFilter(request, response, filterChainMock));

        assertSame(failure, exception);
        assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        verifyNoInteractions(exceptionResolverMock);
    }

    private static Stream<Arguments> invalidAuthorizationHeaders() {
        return Stream.of(
                Arguments.of(null, "Bearer access token is required"),
                Arguments.of("", INVALID_SCHEME_MESSAGE),
                Arguments.of(BASIC_AUTHORIZATION_HEADER, INVALID_SCHEME_MESSAGE),
                Arguments.of(BEARER_SCHEME, INVALID_SCHEME_MESSAGE),
                Arguments.of("Bearer\ttest-access-token", INVALID_SCHEME_MESSAGE),
                Arguments.of(" Bearer test-access-token", INVALID_SCHEME_MESSAGE),
                Arguments.of(BEARER_PREFIX, EMPTY_TOKEN_MESSAGE),
                Arguments.of("Bearer    ", EMPTY_TOKEN_MESSAGE),
                Arguments.of("Bearer \t", EMPTY_TOKEN_MESSAGE));
    }

    private static Stream<Arguments> unresolvedFailures() {
        return Stream.of(
                Arguments.of(new InvalidAccessTokenException(INVALID_SIGNATURE_MESSAGE), BEARER_SCHEME),
                Arguments.of(new InvalidServiceResponseException(ISSUER_UNAVAILABLE_MESSAGE), null));
    }

    private static Stream<Exception> downstreamFailures() {
        return Stream.of(new ServletException("Downstream servlet failure"),
                new IOException("Downstream I/O failure"),
                new InvalidServiceResponseException("Downstream service failure"));
    }
}
