package janus.auth.oauth2.authorization.adapter.in.web;

import janus.auth.oauth2.authorization.adapter.in.web.dto.PendingAuthorizationResponse;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationInput;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationError;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.ResponseType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;

import java.util.UUID;

import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.CLIENT_ID;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.CODE_CHALLENGE;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.ERROR_CODE_PATH;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.NO_STORE;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.REDIRECT_URI;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.SCOPE;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.STATE;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.createAuthorizationInput;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.createPendingAuthorization;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class AuthorizationControllerTest extends AuthorizationBrowserTestSupport {

    private static final String RESPONSE_TYPE_PARAMETER = "response_type";
    private static final String CLIENT_ID_PARAMETER = "client_id";
    private static final String REDIRECT_URI_PARAMETER = "redirect_uri";
    private static final String SCOPE_PARAMETER = "scope";
    private static final String STATE_PARAMETER = "state";
    private static final String CODE_CHALLENGE_PARAMETER = "code_challenge";
    private static final String CODE_CHALLENGE_METHOD_PARAMETER = "code_challenge_method";
    private static final String REJECTION_MESSAGE = "Consent required";

    @Test
    void testWhenAuthorizationBegins_thenStoreAttemptAndReturnUsableCsrfToken() throws Exception {
        when(authorizationUseCaseMock.authorize(createAuthorizationInput())).thenReturn(createPendingAuthorization());

        var result = mockMvc.perform(get(AuthorizationController.PATH)
                        .param(RESPONSE_TYPE_PARAMETER, ResponseType.CODE.value())
                        .param(CLIENT_ID_PARAMETER, CLIENT_ID)
                        .param(REDIRECT_URI_PARAMETER, REDIRECT_URI.toString())
                        .param(SCOPE_PARAMETER, SCOPE)
                        .param(STATE_PARAMETER, STATE)
                        .param(CODE_CHALLENGE_PARAMETER, CODE_CHALLENGE)
                        .param(CODE_CHALLENGE_METHOD_PARAMETER, CodeChallengeMethod.S256.value()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andReturn();

        var response = objectMapper.readValue(result.getResponse().getContentAsString(), PendingAuthorizationResponse.class);
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        var attempt = attempt(session);
        assertNotNull(attempt.id());
        assertEquals(attempt.id(), response.attemptId());
        assertEquals(createPendingAuthorization(), attempt.pendingAuthorization());
        assertNull(attempt.userId());
        var csrfToken = (CsrfToken) result.getRequest().getAttribute(CsrfToken.class.getName());
        assertEquals(csrfToken.getHeaderName(), response.csrfHeaderName());
        assertEquals(csrfToken.getToken(), response.csrfToken());
        assertNotNull(csrfTokenRepository.loadToken(result.getRequest()));
        verify(authorizationUseCaseMock).authorize(createAuthorizationInput());
        verifyNoInteractions(loginAttemptLimiterMock);
    }

    @Test
    void testWhenAnotherAuthorizationBegins_thenReplacePreviousAttemptInSameSession() throws Exception {
        var first = beginAuthorization();
        var session = (MockHttpSession) first.getRequest().getSession(false);
        UUID previousId = attempt(session).id();
        String sessionId = session.getId();

        var second = mockMvc.perform(get(AuthorizationController.PATH).session(session))
                .andExpect(status().isOk()).andReturn();

        assertSame(session, second.getRequest().getSession(false));
        assertEquals(sessionId, session.getId());
        assertNotEquals(previousId, attempt(session).id());
        assertNull(attempt(session).userId());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void testWhenParametersOmittedEmptyOrWhitespace_thenForwardTheirDefinedValues(String value) throws Exception {
        String expected = value == null || value.isEmpty() ? null : value;
        var input = new AuthorizationInput(expected, expected, expected, expected, expected, expected, expected);
        when(authorizationUseCaseMock.authorize(input)).thenReturn(createPendingAuthorization());
        var request = get(AuthorizationController.PATH);
        if (value != null) {
            for (String name : new String[]{RESPONSE_TYPE_PARAMETER, CLIENT_ID_PARAMETER, REDIRECT_URI_PARAMETER,
                    SCOPE_PARAMETER, STATE_PARAMETER, CODE_CHALLENGE_PARAMETER, CODE_CHALLENGE_METHOD_PARAMETER}) {
                request.param(name, value);
            }
        }

        mockMvc.perform(request).andExpect(status().isOk());

        verify(authorizationUseCaseMock).authorize(input);
    }

    @ParameterizedTest
    @ValueSource(strings = {CLIENT_ID_PARAMETER, STATE_PARAMETER})
    void testWhenAuthorizationParameterRepeated_thenRejectLocallyBeforeUseCase(String name) throws Exception {
        mockMvc.perform(get(AuthorizationController.PATH).param(name, CLIENT_ID, CLIENT_ID))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("invalid_request"));

        verifyNoInteractions(authorizationUseCaseMock, loginAttemptLimiterMock);
    }

    @Test
    void testWhenClientOrRedirectCannotBeTrusted_thenReturnLocalErrorAndPreservePreviousAttempt() throws Exception {
        var first = beginAuthorization();
        var session = (MockHttpSession) first.getRequest().getSession(false);
        var previousAttempt = attempt(session);
        clearInvocations(authorizationUseCaseMock);
        when(authorizationUseCaseMock.authorize(any())).thenThrow(
                new AuthorizationException(AuthorizationError.UNAUTHORIZED_CLIENT, REJECTION_MESSAGE));

        mockMvc.perform(get(AuthorizationController.PATH).session(session))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("unauthorized_client"));

        assertSame(previousAttempt, attempt(session));
    }

    @Test
    void testWhenAuthorizationErrorHasValidatedRedirect_thenSupportBrowserAndJsonRequests() throws Exception {
        when(authorizationUseCaseMock.authorize(any())).thenThrow(new AuthorizationException(
                AuthorizationError.ACCESS_DENIED, REJECTION_MESSAGE, REDIRECT_URI, STATE));
        String callback = REDIRECT_URI
                + "&error=access_denied&error_description=Consent+required&state=state+%26+return%3D%2Fprofile";

        mockMvc.perform(get(AuthorizationController.PATH))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().string(HttpHeaders.LOCATION, callback));

        mockMvc.perform(get(AuthorizationController.PATH).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.redirectUrl").value(callback));
    }
}
