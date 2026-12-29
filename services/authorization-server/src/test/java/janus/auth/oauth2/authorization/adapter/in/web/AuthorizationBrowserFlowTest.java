package janus.auth.oauth2.authorization.adapter.in.web;

import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationConsentRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.PendingAuthorizationResponse;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationOutput;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationError;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.auth.oauth2.authorization.domain.exception.LoginRateLimitException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockCookie;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;

import java.time.Duration;
import java.util.Optional;
import java.util.stream.Stream;

import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.EMAIL;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.ERROR_CODE_PATH;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.NO_STORE;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.OTHER_ATTEMPT_ID;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.PASSWORD;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.REDIRECT_URI;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.STATE;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.TENANT_ID;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class AuthorizationBrowserFlowTest extends AuthorizationBrowserTestSupport {

    private static final String CODE = "authorization code&value";
    private static final String REDIRECT_URL_PATH = "$.redirectUrl";
    private static final String CSRF_PARAMETER = "_csrf";
    private static final String INVALID_REQUEST_CODE = "INVALID_REQUEST";
    private static final String FORBIDDEN_CODE = "FORBIDDEN";
    private static final String REJECTION_MESSAGE = "Consent denied";
    private static final String MALFORMED_JSON = "{";
    private static final long RETRY_AFTER_SECONDS = 45;
    private static final String SESSION_COOKIE_NAME = "JANUS_AUTHORIZATION_SESSION";
    private static final String SESSION_COOKIE_PATH = "/oauth2";
    private static final String SESSION_COOKIE_DOMAIN = "auth.example.com";

    @Test
    void testWhenBrowserLogsInAndConsents_thenRotateSessionAndCsrfAndConsumeAttempt() throws Exception {
        var authorization = beginAuthorization();
        var response = objectMapper.readValue(authorization.getResponse().getContentAsString(), PendingAuthorizationResponse.class);
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var unauthenticated = attempt(session);
        String oldSessionId = session.getId();
        var oldCsrf = new DefaultCsrfToken(response.csrfHeaderName(), CSRF_PARAMETER, response.csrfToken());
        String oldStoredToken = csrfTokenRepository.loadToken(authorization.getRequest()).getToken();
        clearInvocations(authorizationUseCaseMock);
        when(authorizationUseCaseMock.verifyUser(unauthenticated.pendingAuthorization(), EMAIL, PASSWORD))
                .thenReturn(Optional.of(USER_ID));

        var login = mockMvc.perform(loginRequest(session, oldCsrf))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andReturn();

        assertNotEquals(oldSessionId, session.getId());
        var authenticated = attempt(session);
        assertEquals(unauthenticated.id(), authenticated.id());
        assertEquals(unauthenticated.pendingAuthorization(), authenticated.pendingAuthorization());
        assertEquals(USER_ID, authenticated.userId());
        String newToken = login.getResponse().getHeader(oldCsrf.getHeaderName());
        assertNotNull(newToken);
        assertNotEquals(oldStoredToken, csrfTokenRepository.loadToken(login.getRequest()).getToken());
        var newCsrf = new DefaultCsrfToken(oldCsrf.getHeaderName(), CSRF_PARAMETER, newToken);
        var order = inOrder(loginAttemptLimiterMock, authorizationUseCaseMock);
        order.verify(loginAttemptLimiterMock).checkAllowed(TENANT_ID, EMAIL);
        order.verify(authorizationUseCaseMock).verifyUser(unauthenticated.pendingAuthorization(), EMAIL, PASSWORD);

        mockMvc.perform(consentRequest(session, oldCsrf, true))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE));
        assertSame(authenticated, attempt(session));
        verifyNoMoreInteractions(authorizationUseCaseMock);

        when(authorizationUseCaseMock.completeAuthorization(authenticated.id(), authenticated.pendingAuthorization(), USER_ID, true))
                .thenReturn(new AuthorizationOutput(REDIRECT_URI, CODE, STATE));
        var consentRequest = consentRequest(session, newCsrf, true);
        mockMvc.perform(consentRequest)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath(REDIRECT_URL_PATH).value(
                        REDIRECT_URI + "&code=authorization+code%26value&state=state+%26+return%3D%2Fprofile"));
        assertNull(session.getAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE));
        verify(authorizationUseCaseMock).completeAuthorization(authenticated.id(), authenticated.pendingAuthorization(), USER_ID, true);

        clearInvocations(authorizationUseCaseMock, loginAttemptLimiterMock);
        mockMvc.perform(consentRequest).andExpect(status().isBadRequest());
        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    @Test
    void testWhenCredentialsRejected_thenPreserveUnauthenticatedAttemptAndCsrf() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var originalAttempt = attempt(session);
        String sessionId = session.getId();
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        var storedToken = csrfTokenRepository.loadToken(authorization.getRequest());
        clearInvocations(authorizationUseCaseMock);
        when(authorizationUseCaseMock.verifyUser(originalAttempt.pendingAuthorization(), EMAIL, PASSWORD))
                .thenReturn(Optional.empty());

        var login = mockMvc.perform(loginRequest(session, token))
                .andExpect(status().isForbidden())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(token.getHeaderName()))
                .andReturn();

        assertEquals(sessionId, session.getId());
        assertSame(originalAttempt, attempt(session));
        assertEquals(storedToken.getToken(), csrfTokenRepository.loadToken(login.getRequest()).getToken());
        var order = inOrder(loginAttemptLimiterMock, authorizationUseCaseMock);
        order.verify(loginAttemptLimiterMock).checkAllowed(TENANT_ID, EMAIL);
        order.verify(authorizationUseCaseMock).verifyUser(originalAttempt.pendingAuthorization(), EMAIL, PASSWORD);
    }

    @Test
    void testWhenLoginRateLimited_thenReturnRetryAfterBeforeCredentialVerification() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var originalAttempt = attempt(session);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        clearInvocations(authorizationUseCaseMock);
        doThrow(new LoginRateLimitException(RETRY_AFTER_SECONDS)).when(loginAttemptLimiterMock).checkAllowed(TENANT_ID, EMAIL);

        mockMvc.perform(loginRequest(session, token))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, Long.toString(RETRY_AFTER_SECONDS)))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE));

        assertSame(originalAttempt, attempt(session));
        verifyNoInteractions(authorizationUseCaseMock);
    }

    @ParameterizedTest
    @EnumSource(InvalidAttempt.class)
    void testWhenLoginAttemptInvalid_thenRejectBeforeLimiterOrCredentials(InvalidAttempt invalidAttempt) throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var request = loginRequest(session, (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName()));
        replaceAttempt(session, invalidAttempt);
        clearInvocations(authorizationUseCaseMock);

        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST_CODE));

        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    @Test
    void testWhenAttemptReplacedDuringVerification_thenRejectWithoutAuthenticatingReplacement() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var originalAttempt = attempt(session);
        String originalSessionId = session.getId();
        var request = loginRequest(session, (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName()));
        var replacement = new AuthorizationAttempt(OTHER_ATTEMPT_ID, originalAttempt.pendingAuthorization(), null);
        when(authorizationUseCaseMock.verifyUser(originalAttempt.pendingAuthorization(), EMAIL, PASSWORD)).thenAnswer(invocation -> {
            // Change state at the outbound verification boundary to exercise the controller's second check.
            session.setAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE, replacement);
            return Optional.of(USER_ID);
        });

        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST_CODE));

        assertEquals(originalSessionId, session.getId());
        assertSame(replacement, attempt(session));
        assertNull(attempt(session).userId());
    }

    @Test
    void testWhenSessionInvalidatedDuringVerification_thenRejectExpiredAttempt() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var originalAttempt = attempt(session);
        var request = loginRequest(session, (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName()));
        when(authorizationUseCaseMock.verifyUser(originalAttempt.pendingAuthorization(), EMAIL, PASSWORD)).thenAnswer(invocation -> {
            session.invalidate();
            return Optional.of(USER_ID);
        });

        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST_CODE));

        assertTrue(session.isInvalid());
    }

    @ParameterizedTest
    @MethodSource("invalidLoginBodies")
    void testWhenLoginBodyInvalid_thenReturnEmptyScopedErrorBeforeUseCases(String body) throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        clearInvocations(authorizationUseCaseMock);

        mockMvc.perform(post(AuthorizationLoginController.PATH).session(session)
                        .header(token.getHeaderName(), token.getToken()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE));

        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    private static Stream<String> invalidLoginBodies() {
        return Stream.of(MALFORMED_JSON, "{}", """
                {"attemptId":"11fb2813-8db6-4e31-b836-f3cd09bd08b0","email":" ","password":" "}
                """);
    }

    @ParameterizedTest
    @MethodSource("invalidConsentBodies")
    void testWhenConsentBodyInvalid_thenUseGeneralValidationAdviceAndPreserveAttempt(String body, String errorCode)
            throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var authenticated = authenticateAttempt(session);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        clearInvocations(authorizationUseCaseMock);

        mockMvc.perform(post(AuthorizationConsentController.PATH).session(session)
                        .header(token.getHeaderName(), token.getToken()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(errorCode));

        assertSame(authenticated, attempt(session));
        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    private static Stream<Arguments> invalidConsentBodies() {
        return Stream.of(Arguments.of(MALFORMED_JSON, "MALFORMED_REQUEST"), Arguments.of("""
                {"attemptId":"11fb2813-8db6-4e31-b836-f3cd09bd08b0","approved":null}
                """, "VALIDATION_ERROR"));
    }

    @Test
    void testWhenConsentAttemptUnauthenticated_thenRejectBeforeCompletingAuthorization() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var originalAttempt = attempt(session);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        clearInvocations(authorizationUseCaseMock);

        mockMvc.perform(consentRequest(session, token, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_REQUEST_CODE));

        assertSame(originalAttempt, attempt(session));
        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    @Test
    void testWhenConsentAttemptIdDoesNotMatch_thenPreserveAuthenticatedAttempt() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var authenticated = authenticateAttempt(session);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        clearInvocations(authorizationUseCaseMock);

        mockMvc.perform(post(AuthorizationConsentController.PATH).session(session)
                        .header(token.getHeaderName(), token.getToken()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthorizationConsentRequest(OTHER_ATTEMPT_ID, true))))
                .andExpect(status().isBadRequest());

        assertSame(authenticated, attempt(session));
        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    @Test
    void testWhenConsentApprovedWithoutState_thenReturnCallbackWithCodeOnly() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var authenticated = authenticateAttempt(session);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        when(authorizationUseCaseMock.completeAuthorization(authenticated.id(), authenticated.pendingAuthorization(), USER_ID, true))
                .thenReturn(new AuthorizationOutput(REDIRECT_URI, CODE, null));

        mockMvc.perform(consentRequest(session, token, true))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath(REDIRECT_URL_PATH).value(REDIRECT_URI + "&code=authorization+code%26value"));

        assertNull(session.getAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE));
    }

    @Test
    void testWhenConsentDeniedWithValidatedRedirect_thenReturnErrorCallbackAndConsumeAttempt() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var authenticated = authenticateAttempt(session);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        when(authorizationUseCaseMock.completeAuthorization(authenticated.id(), authenticated.pendingAuthorization(), USER_ID, false))
                .thenThrow(new AuthorizationException(AuthorizationError.ACCESS_DENIED, REJECTION_MESSAGE, REDIRECT_URI, STATE));

        mockMvc.perform(consentRequest(session, token, false))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath(REDIRECT_URL_PATH).value(
                        REDIRECT_URI + "&error=access_denied&error_description=Consent+denied&state=state+%26+return%3D%2Fprofile"));

        assertNull(session.getAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE));
        verify(authorizationUseCaseMock).completeAuthorization(authenticated.id(), authenticated.pendingAuthorization(), USER_ID, false);
    }

    @Test
    void testWhenConsentFailsWithoutValidatedRedirect_thenReturnLocalErrorAndPreserveAttempt() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var authenticated = authenticateAttempt(session);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        when(authorizationUseCaseMock.completeAuthorization(authenticated.id(), authenticated.pendingAuthorization(), USER_ID, true))
                .thenThrow(new AuthorizationException(AuthorizationError.INVALID_REQUEST, REJECTION_MESSAGE));

        mockMvc.perform(consentRequest(session, token, true))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("invalid_request"));

        assertSame(authenticated, attempt(session));
    }

    @ParameterizedTest
    @MethodSource("csrfRejections")
    void testWhenCsrfMissingOrInvalid_thenRejectEachBrowserMutationBeforeController(String path, String submittedToken)
            throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var originalAttempt = attempt(session);
        var csrf = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        clearInvocations(authorizationUseCaseMock);
        var request = post(path).session(session).contentType(MediaType.APPLICATION_JSON);
        if (submittedToken != null) {
            request.header(csrf.getHeaderName(), submittedToken);
        }

        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(FORBIDDEN_CODE));

        assertSame(originalAttempt, attempt(session));
        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    private static Stream<Arguments> csrfRejections() {
        return Stream.of(AuthorizationLoginController.PATH, AuthorizationConsentController.PATH, AuthorizationLogoutController.PATH)
                .flatMap(path -> Stream.of(Arguments.of(path, null), Arguments.of(path, "invalid-csrf-token")));
    }

    @Test
    void testWhenCsrfBelongsToAnotherSession_thenRejectBeforeCredentialVerification() throws Exception {
        var first = beginAuthorization();
        var foreignToken = (CsrfToken) first.getRequest().getAttribute(CsrfToken.class.getName());
        var second = beginAuthorization();
        var session = (MockHttpSession) second.getRequest().getSession(false);
        var originalAttempt = attempt(session);
        clearInvocations(authorizationUseCaseMock);

        mockMvc.perform(loginRequest(session, foreignToken))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE));

        assertSame(originalAttempt, attempt(session));
        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {AuthorizationLoginController.PATH, AuthorizationConsentController.PATH, AuthorizationLogoutController.PATH})
    void testWhenBrowserMutationHasNoSession_thenRejectBeforeUseCases(String path) throws Exception {
        mockMvc.perform(post(path)).andExpect(status().isForbidden());

        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    @Test
    void testWhenLogoutHasValidCsrf_thenInvalidateSessionAndExpireConfiguredCookie() throws Exception {
        var authorization = beginAuthorization();
        var session = (MockHttpSession) authorization.getRequest().getSession(false);
        var token = (CsrfToken) authorization.getRequest().getAttribute(CsrfToken.class.getName());
        clearInvocations(authorizationUseCaseMock);
        // MockMvc does not run the embedded container's session-cookie property binding.
        var configuration = session.getServletContext().getSessionCookieConfig();
        configuration.setName(SESSION_COOKIE_NAME);
        configuration.setPath(SESSION_COOKIE_PATH);
        configuration.setDomain(SESSION_COOKIE_DOMAIN);
        configuration.setHttpOnly(true);
        configuration.setSecure(true);

        var logout = mockMvc.perform(post(AuthorizationLogoutController.PATH).session(session)
                        .header(token.getHeaderName(), token.getToken()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andReturn();

        assertTrue(session.isInvalid());
        var cookie = MockCookie.parse(logout.getResponse().getHeader(HttpHeaders.SET_COOKIE));
        assertEquals(SESSION_COOKIE_NAME, cookie.getName());
        assertEquals("", cookie.getValue());
        assertEquals(SESSION_COOKIE_PATH, cookie.getPath());
        assertEquals(SESSION_COOKIE_DOMAIN, cookie.getDomain());
        assertEquals(Duration.ZERO.toSeconds(), cookie.getMaxAge());
        assertTrue(cookie.isHttpOnly());
        assertTrue(cookie.getSecure());
        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    private AuthorizationAttempt authenticateAttempt(MockHttpSession session) {
        var current = attempt(session);
        var authenticated = new AuthorizationAttempt(current.id(), current.pendingAuthorization(), USER_ID);
        session.setAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE, authenticated);
        return authenticated;
    }

    private void replaceAttempt(MockHttpSession session, InvalidAttempt invalidAttempt) {
        var current = attempt(session);
        Object replacement = switch (invalidAttempt) {
            case MISSING -> null;
            case WRONG_TYPE -> new Object();
            case DIFFERENT_ID -> new AuthorizationAttempt(OTHER_ATTEMPT_ID, current.pendingAuthorization(), null);
            case AUTHENTICATED -> new AuthorizationAttempt(current.id(), current.pendingAuthorization(), USER_ID);
        };
        session.setAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE, replacement);
    }

    private enum InvalidAttempt { MISSING, WRONG_TYPE, DIFFERENT_ID, AUTHENTICATED }
}
