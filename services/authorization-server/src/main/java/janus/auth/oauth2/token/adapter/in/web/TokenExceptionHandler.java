package janus.auth.oauth2.token.adapter.in.web;

import janus.auth.oauth2.token.adapter.in.web.dto.TokenErrorResponse;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Uses OAuth error bodies instead of the general Janus API response format.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-5.2">RFC 6749, Section 5.2</a>
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {TokenController.class, TokenRevocationController.class})
public class TokenExceptionHandler {

    @ExceptionHandler(TokenException.class)
    ResponseEntity<TokenErrorResponse> handleTokenException(TokenException ex) {
        return errorResponse(ex.getHttpStatus(), ex.getErrorCode(), ex.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<TokenErrorResponse> handleMalformedRequest() {
        return errorResponse(HttpStatus.BAD_REQUEST, TokenError.INVALID_REQUEST.value(), "Malformed token request");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<TokenErrorResponse> handleUnexpectedException(Exception ex) {
        log.error("OAuth token request failed", ex);
        return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "server_error", "Could not process the token request");
    }

    private ResponseEntity<TokenErrorResponse> errorResponse(HttpStatus status, String error, String description) {
        var response = ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache");
        if (status == HttpStatus.UNAUTHORIZED) {
            response.header(HttpHeaders.WWW_AUTHENTICATE, "Basic");
        }
        return response.body(new TokenErrorResponse(error, description));
    }
}
