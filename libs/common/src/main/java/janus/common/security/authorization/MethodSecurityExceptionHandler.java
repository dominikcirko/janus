package janus.common.security.authorization;

import jakarta.servlet.http.HttpServletRequest;
import janus.common.exceptionhandler.dto.ApiResponse;
import janus.common.exceptionhandler.dto.ErrorDetails;
import janus.common.security.authorization.exception.InsufficientScopeException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MethodSecurityExceptionHandler {

    /**
     * Reports insufficient token privileges with 403 and a Bearer challenge.
     * Includes the scope needed to access the operation.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6750#section-3">RFC 6750, Section 3</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6750#section-3.1">RFC 6750, Section 3.1</a>
     */
    @ExceptionHandler(InsufficientScopeException.class)
    public ResponseEntity<ApiResponse<Void>> handleInsufficientScope(
            InsufficientScopeException ex, HttpServletRequest request) {
        var error = ErrorDetails.builder()
                .errorCode("INSUFFICIENT_SCOPE")
                .message(ex.getMessage())
                .statusCode(HttpStatus.FORBIDDEN.value())
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"insufficient_scope\", scope=\"" + ex.getRequiredScope().value() + "\"")
                .body(ApiResponse.error(error, request.getRequestURI()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(HttpServletRequest request) {
        var error = ErrorDetails.builder()
                .errorCode("FORBIDDEN")
                .message("Access denied")
                .statusCode(HttpStatus.FORBIDDEN.value())
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.error(error, request.getRequestURI()));
    }
}
