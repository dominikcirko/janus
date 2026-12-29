package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationConsentRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationCompletionResponse;
import janus.auth.oauth2.authorization.application.port.usecase.AuthorizationUseCase;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationOutput;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

import java.util.LinkedHashMap;

@RestController
@RequiredArgsConstructor
public class AuthorizationConsentController {

    public static final String PATH = "/oauth2/consent";

    private final AuthorizationUseCase authorizationUseCase;

    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthorizationCompletionResponse> consent(@Valid @RequestBody AuthorizationConsentRequest request,
                                        HttpServletRequest servletRequest) {
        var session = servletRequest.getSession(false);
        if (session == null) {
            throw new InvalidRequestException("Missing or expired authorization attempt");
        }

        AuthorizationOutput output;
        synchronized (WebUtils.getSessionMutex(session)) {
            if (!(session.getAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE) instanceof AuthorizationAttempt attempt)
                    || !attempt.id().equals(request.attemptId())
                    || attempt.userId() == null) {
                throw new InvalidRequestException("An authenticated authorization attempt is required for consent");
            }

            try {
                output = authorizationUseCase.completeAuthorization(
                        attempt.id(), attempt.pendingAuthorization(), attempt.userId(), request.approved()
                );
            } catch (AuthorizationException ex) {
                if (ex.getValidatedRedirectUri() != null) {
                    session.removeAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE);
                }
                throw ex;
            }
            session.removeAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE);
        }

        var parameters = new LinkedHashMap<String, String>();
        parameters.put("code", output.code());
        if (output.state() != null) {
            parameters.put("state", output.state());
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new AuthorizationCompletionResponse(
                        AuthorizationRedirectUri.appendParameters(output.validatedRedirectUri(), parameters)));
    }
}
