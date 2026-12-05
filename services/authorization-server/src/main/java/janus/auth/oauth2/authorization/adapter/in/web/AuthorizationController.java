package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.PendingAuthorizationResponse;
import janus.auth.oauth2.authorization.adapter.in.web.mapper.AuthorizationWebMapper;
import janus.auth.oauth2.authorization.application.port.usecase.AuthorizationUseCase;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationError;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping(AuthorizationController.PATH)
public class AuthorizationController {

    public static final String PATH = "/oauth2/authorize";

    private final AuthorizationUseCase authorizationUseCase;
    private final AuthorizationWebMapper authorizationWebMapper;

    @GetMapping
    public ResponseEntity<PendingAuthorizationResponse> authorize(
            @RequestParam MultiValueMap<String, String> parameters, HttpServletRequest servletRequest,
            @RequestAttribute("_csrf") CsrfToken csrfToken) {
        var request = readAuthorizationRequest(parameters);
        var pendingAuthorization = authorizationUseCase.authorize(authorizationWebMapper.toInput(request));
        var attempt = new AuthorizationAttempt(UUID.randomUUID(), pendingAuthorization, null);

        var session = servletRequest.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            session.setAttribute(AuthorizationAttempt.SESSION_ATTRIBUTE, attempt);
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new PendingAuthorizationResponse(attempt.id(), csrfToken.getToken(), csrfToken.getHeaderName()));
    }

    private AuthorizationRequest readAuthorizationRequest(MultiValueMap<String, String> parameters) {
        return new AuthorizationRequest(
                readParameter(parameters, "response_type"),
                readParameter(parameters, "client_id"),
                readParameter(parameters, "redirect_uri"),
                readParameter(parameters, "scope"),
                readParameter(parameters, "state"),
                readParameter(parameters, "code_challenge"),
                readParameter(parameters, "code_challenge_method")
        );
    }

    /**
     * Treats empty authorization parameters as omitted and rejects repeated
     * parameters with {@code invalid_request}.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-3.1">RFC 6749, Section 3.1</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.2.1">RFC 6749, Section 4.1.2.1</a>
     */
    private String readParameter(MultiValueMap<String, String> parameters, String name) {
        var values = parameters.get(name);
        if (values == null) {
            return null;
        }
        if (values.size() != 1) {
            throw new AuthorizationException(AuthorizationError.INVALID_REQUEST, name + " must appear only once");
        }

        String value = values.getFirst();
        if (value.isEmpty()) {
            return null;
        }
        return value;
    }
}
