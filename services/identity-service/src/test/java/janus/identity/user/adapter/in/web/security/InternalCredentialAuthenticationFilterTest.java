package janus.identity.user.adapter.in.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.identity.user.adapter.in.web.InternalAuthenticationController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
public class InternalCredentialAuthenticationFilterTest {

    private static final String TEST_SERVICE_TOKEN = "test-service-token";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String BEARER_SCHEME = "Bearer";
    private static final String VALID_AUTHORIZATION = BEARER_PREFIX + TEST_SERVICE_TOKEN;
    private static final String WRONG_AUTHORIZATION = BEARER_PREFIX + "wrong-service-token";
    private static final String NO_STORE = "no-store";
    private static final String SPACE = " ";
    private static final String TAB = "\t";
    private static final String NEWLINE = "\n";
    private static final String DOWNSTREAM_RESPONSE = "downstream response";
    private static final String DOWNSTREAM_FAILURE_MESSAGE = "Downstream failed";

    @Mock
    private FilterChain filterChainMock;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private InternalCredentialAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest(HttpMethod.POST.name(), InternalAuthenticationController.PATH);
        response = new MockHttpServletResponse();
        filter = new InternalCredentialAuthenticationFilter(TEST_SERVICE_TOKEN);
    }

    @ParameterizedTest
    @MethodSource("validAuthorizationHeaders")
    void testWhenServiceTokenMatches_thenSetNoStoreBeforeContinuingAndPreserveResponse(String authorization)
            throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, authorization);
        doAnswer(_ -> {
            assertEquals(NO_STORE, response.getHeader(HttpHeaders.CACHE_CONTROL));
            response.setStatus(HttpStatus.ACCEPTED.value());
            response.getWriter().write(DOWNSTREAM_RESPONSE);
            response.flushBuffer();
            return null;
        }).when(filterChainMock).doFilter(request, response);

        filter.doFilter(request, response, filterChainMock);

        verify(filterChainMock).doFilter(request, response);
        assertEquals(HttpStatus.ACCEPTED.value(), response.getStatus());
        assertEquals(DOWNSTREAM_RESPONSE, response.getContentAsString());
        assertEquals(NO_STORE, response.getHeader(HttpHeaders.CACHE_CONTROL));
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void testWhenAuthorizationMissing_thenRejectBeforeContinuing() throws Exception {
        filter.doFilter(request, response, filterChainMock);

        assertUnauthorizedResponse();
        verifyNoInteractions(filterChainMock);
    }

    @ParameterizedTest
    @MethodSource("invalidAuthorizationHeaders")
    void testWhenAuthorizationInvalid_thenRejectBeforeContinuing(String authorization) throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, authorization);

        filter.doFilter(request, response, filterChainMock);

        assertUnauthorizedResponse();
        verifyNoInteractions(filterChainMock);
    }

    @ParameterizedTest
    @MethodSource("duplicateAuthorizationHeaders")
    void testWhenAuthorizationHeadersDuplicated_thenRejectEvenIfOneTokenMatches(List<String> authorizations)
            throws Exception {
        authorizations.forEach(value -> request.addHeader(HttpHeaders.AUTHORIZATION, value));

        filter.doFilter(request, response, filterChainMock);

        assertUnauthorizedResponse();
        verifyNoInteractions(filterChainMock);
    }

    @Test
    void testWhenConfiguredTokenHasSurroundingWhitespace_thenMatchStrippedToken() throws Exception {
        filter = new InternalCredentialAuthenticationFilter(TAB + TEST_SERVICE_TOKEN + NEWLINE);
        request.addHeader(HttpHeaders.AUTHORIZATION, VALID_AUTHORIZATION);

        filter.doFilter(request, response, filterChainMock);

        verify(filterChainMock).doFilter(request, response);
        assertEquals(NO_STORE, response.getHeader(HttpHeaders.CACHE_CONTROL));
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    @ParameterizedTest
    @MethodSource("blankTokens")
    void testWhenConfiguredTokenBlank_thenRejectEmptyBearerCredentials(String token) throws Exception {
        filter = new InternalCredentialAuthenticationFilter(token);
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX);

        filter.doFilter(request, response, filterChainMock);

        assertUnauthorizedResponse();
        verifyNoInteractions(filterChainMock);
    }

    @ParameterizedTest
    @MethodSource("downstreamFailures")
    void testWhenDownstreamFails_thenPropagateFailureAndKeepNoStoreWithoutBearerChallenge(Exception failure)
            throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, VALID_AUTHORIZATION);
        doThrow(failure).when(filterChainMock).doFilter(request, response);

        var exception = assertThrows(Exception.class, () -> filter.doFilter(request, response, filterChainMock));

        assertSame(failure, exception);
        assertEquals(NO_STORE, response.getHeader(HttpHeaders.CACHE_CONTROL));
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    private void assertUnauthorizedResponse() throws IOException {
        assertEquals(HttpStatus.UNAUTHORIZED.value(), response.getStatus());
        assertEquals(BEARER_SCHEME, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertEquals(NO_STORE, response.getHeader(HttpHeaders.CACHE_CONTROL));
        assertTrue(response.getContentAsString().isEmpty());
    }

    private static Stream<String> validAuthorizationHeaders() {
        return Stream.of(VALID_AUTHORIZATION, "bEaReR " + TEST_SERVICE_TOKEN,
                BEARER_PREFIX + SPACE + TEST_SERVICE_TOKEN, BEARER_PREFIX + TAB + TEST_SERVICE_TOKEN);
    }

    private static Stream<String> invalidAuthorizationHeaders() {
        return Stream.of("", "Basic " + TEST_SERVICE_TOKEN, BEARER_SCHEME, BEARER_PREFIX,
                BEARER_SCHEME + TEST_SERVICE_TOKEN, WRONG_AUTHORIZATION,
                BEARER_PREFIX + TEST_SERVICE_TOKEN.toUpperCase(Locale.ROOT),
                VALID_AUTHORIZATION + "-extra", BEARER_PREFIX + "prefix-" + TEST_SERVICE_TOKEN,
                VALID_AUTHORIZATION + SPACE, SPACE + VALID_AUTHORIZATION,
                VALID_AUTHORIZATION + ", " + VALID_AUTHORIZATION);
    }

    private static Stream<Arguments> duplicateAuthorizationHeaders() {
        return Stream.of(
                Arguments.of(List.of(VALID_AUTHORIZATION, VALID_AUTHORIZATION)),
                Arguments.of(List.of(VALID_AUTHORIZATION, WRONG_AUTHORIZATION)),
                Arguments.of(List.of(WRONG_AUTHORIZATION, VALID_AUTHORIZATION)));
    }

    private static Stream<String> blankTokens() {
        return Stream.of("", SPACE, TAB, NEWLINE);
    }

    private static Stream<Exception> downstreamFailures() {
        return Stream.of(new IOException(DOWNSTREAM_FAILURE_MESSAGE),
                new ServletException(DOWNSTREAM_FAILURE_MESSAGE),
                new InvalidServiceResponseException(DOWNSTREAM_FAILURE_MESSAGE));
    }
}
