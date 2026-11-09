package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.common.exceptionhandler.dto.ApiResponse;
import janus.common.exceptionhandler.dto.ErrorDetails;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.net.URLEncoder;

import static java.nio.charset.StandardCharsets.UTF_8;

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
    public ResponseEntity<?> handleAuthorizationException(
            AuthorizationException ex,
            HttpServletRequest request
    ) {
        log.warn("Authorization request rejected: {}", ex.getMessage());

        if (ex.getValidatedRedirectUri() == null) {
            return localErrorResponse(ex, request);
        }

        return ResponseEntity
                .status(HttpStatus.FOUND)
                .location(buildErrorRedirectUri(ex))
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private URI buildErrorRedirectUri(AuthorizationException ex) {
        String redirectUri = ex.getValidatedRedirectUri().toASCIIString();
        var location = new StringBuilder(redirectUri);
        int queryStart = redirectUri.indexOf('?');
        if (queryStart < 0) {
            location.append('?');
        } else if (queryStart < redirectUri.length() - 1) {
            location.append('&');
        }
        location.append("error=").append(ex.getErrorCode())
                .append("&error_description=").append(URLEncoder.encode(ex.getMessage(), UTF_8));

        if (ex.getState() != null) {
            location.append("&state=").append(URLEncoder.encode(ex.getState(), UTF_8));
        }

        return URI.create(location.toString());
    }

    private ResponseEntity<ApiResponse<Void>> localErrorResponse(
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
