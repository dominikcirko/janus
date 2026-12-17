package janus.auth.oauth2.authorization.adapter.in.web;

import janus.auth.config.CsrfConfig;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationConsentRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationLoginRequest;
import janus.auth.oauth2.authorization.adapter.in.web.mapper.AuthorizationWebMapperImpl;
import janus.auth.oauth2.authorization.application.port.out.LoginAttemptLimiter;
import janus.auth.oauth2.authorization.application.port.usecase.AuthorizationUseCase;
import janus.common.config.web.ExceptionHandlingConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.EMAIL;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.PASSWORD;
import static janus.auth.oauth2.authorization.adapter.in.web.AuthorizationBrowserTestDataFactory.createPendingAuthorization;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AuthorizationController.class, AuthorizationLoginController.class,
        AuthorizationConsentController.class, AuthorizationLogoutController.class})
@Import({CsrfConfig.class, AuthorizationWebMapperImpl.class, AuthorizationExceptionHandler.class,
        AuthorizationLoginExceptionHandler.class, ExceptionHandlingConfig.class})
abstract class AuthorizationBrowserTestSupport {

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    protected HttpSessionCsrfTokenRepository csrfTokenRepository;

    @MockitoBean
    protected AuthorizationUseCase authorizationUseCaseMock;
    @MockitoBean
    protected LoginAttemptLimiter loginAttemptLimiterMock;
    @MockitoBean
    protected LoginFailureEvents loginFailureEventsMock;

    protected MvcResult beginAuthorization() throws Exception {
        when(authorizationUseCaseMock.authorize(any())).thenReturn(createPendingAuthorization());
        return mockMvc.perform(get(AuthorizationController.PATH)).andExpect(status().isOk()).andReturn();
    }

    protected AuthorizationAttempt attempt(MockHttpSession session) {
        return (AuthorizationAttempt) session.getAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE);
    }

    protected MockHttpServletRequestBuilder loginRequest(MockHttpSession session, CsrfToken token) {
        return post(AuthorizationLoginController.PATH).session(session)
                .header(token.getHeaderName(), token.getToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new AuthorizationLoginRequest(attempt(session).id(), EMAIL, PASSWORD)));
    }

    protected MockHttpServletRequestBuilder consentRequest(MockHttpSession session, CsrfToken token, boolean approved) {
        return post(AuthorizationConsentController.PATH).session(session)
                .header(token.getHeaderName(), token.getToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthorizationConsentRequest(attempt(session).id(), approved)));
    }
}
