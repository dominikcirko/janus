package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationLoginRequest;
import janus.auth.oauth2.authorization.application.port.out.LoginAttemptLimiter;
import janus.auth.oauth2.authorization.application.port.usecase.AuthorizationUseCase;
import janus.auth.oauth2.authorization.domain.exception.LoginRateLimitException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.events.authentication.v1.LoginFailureReason;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

@RestController
@RequiredArgsConstructor
public class AuthorizationLoginController {

    public static final String PATH = "/oauth2/login";

    private final AuthorizationUseCase authorizationUseCase;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final LoginFailureEvents loginFailureEvents;
    private final CsrfAuthenticationStrategy authorizationCsrfAuthenticationStrategy;

    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> login(@Valid @RequestBody AuthorizationLoginRequest request,
                                      HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        var session = servletRequest.getSession(false);
        if (session == null
                || !(session.getAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE) instanceof AuthorizationAttempt attempt)
                || !attempt.id().equals(request.attemptId())
                || attempt.userId() != null) {
            throw new InvalidRequestException("Missing, expired, or completed authorization attempt");
        }

        var sessionMutex = WebUtils.getSessionMutex(session);
        try {
            loginAttemptLimiter.checkAllowed(attempt.pendingAuthorization().tenantId(), request.email());
        } catch (LoginRateLimitException ex) {
            loginFailureEvents.publish(attempt, servletRequest, LoginFailureReason.LOGIN_FAILURE_REASON_RATE_LIMITED);
            throw ex;
        }
        var userId = authorizationUseCase.verifyUser(attempt.pendingAuthorization(), request.email(), request.password());
        if (userId.isEmpty()) {
            loginFailureEvents.publish(attempt, servletRequest,
                    LoginFailureReason.LOGIN_FAILURE_REASON_INVALID_CREDENTIALS);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).cacheControl(CacheControl.noStore()).build();
        }

        synchronized (sessionMutex) {
            if (servletRequest.getSession(false) == null
                    || session.getAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE) != attempt) {
                throw new InvalidRequestException("Authorization attempt changed during login");
            }
            servletRequest.changeSessionId();
            session.setAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE,
                    new AuthorizationAttempt(attempt.id(), attempt.pendingAuthorization(), userId.get()));
            authorizationCsrfAuthenticationStrategy.onAuthentication(null, servletRequest, servletResponse);
        }
        var csrfToken = (CsrfToken) servletRequest.getAttribute(CsrfToken.class.getName());
        return ResponseEntity.noContent()
                .header(csrfToken.getHeaderName(), csrfToken.getToken())
                .cacheControl(CacheControl.noStore())
                .build();
    }
}
