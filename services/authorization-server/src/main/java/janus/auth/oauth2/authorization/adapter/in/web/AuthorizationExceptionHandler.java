package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationCompletionResponse;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.common.exceptionhandler.dto.ApiResponse;
import janus.common.exceptionhandler.dto.ErrorDetails;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.HandlerMapping;

import java.net.URI;
import java.util.LinkedHashMap;

/**
 * Handles authorization errors separately because RFC 6749 requires either an error redirect
 * to a validated client URI or a local error when the client or redirect URI cannot be trusted.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.2.1">RFC 6749, Section 4.1.2.1</a>
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "janus.auth.oauth2.authorization")
public class AuthorizationExceptionHandler {

    @ExceptionHandler(AuthorizationException.class)
    ResponseEntity<Object> handleAuthorizationException(
            AuthorizationException ex,
            HttpServletRequest request
    ) {
        log.warn("Authorization request rejected: {}", ex.getMessage());

        if (ex.getValidatedRedirectUri() == null) {
            return localErrorResponse(ex, request);
        }

        if (AuthorizationConsentController.PATH.equals(
                request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)) || acceptsJson(request)) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(new AuthorizationCompletionResponse(buildErrorRedirectUri(ex)));
        }

        HttpStatus redirectStatus = HttpStatus.FOUND;
        if (HttpMethod.POST.matches(request.getMethod())) {
            redirectStatus = HttpStatus.SEE_OTHER;
        }
        return ResponseEntity
                .status(redirectStatus)
                .location(buildErrorRedirectUri(ex))
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private boolean acceptsJson(HttpServletRequest request) {
        return MediaType.parseMediaTypes(request.getHeader(HttpHeaders.ACCEPT)).stream()
                .anyMatch(type -> type.getQualityValue() > 0
                        && type.equalsTypeAndSubtype(MediaType.APPLICATION_JSON));
    }

    private URI buildErrorRedirectUri(AuthorizationException ex) {
        var parameters = new LinkedHashMap<String, String>();
        parameters.put("error", ex.getErrorCode());
        parameters.put("error_description", ex.getMessage());
        if (ex.getState() != null) {
            parameters.put("state", ex.getState());
        }
        return AuthorizationRedirectUri.appendParameters(ex.getValidatedRedirectUri(), parameters);
    }

    private ResponseEntity<Object> localErrorResponse(
            AuthorizationException ex,
            HttpServletRequest request
    ) {
        var errorDetails = ErrorDetails.builder()
                .errorCode(ex.getErrorCode())
                .message(ex.getMessage())
                .statusCode(ex.getHttpStatus().value())
                .build();
        var response = ApiResponse.<Void>error(errorDetails, request.getRequestURI());

        return ResponseEntity
                .status(ex.getHttpStatus())
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}
