package janus.auth.oauth2.authorization.adapter.in.web;

import janus.auth.oauth2.authorization.domain.exception.LoginRateLimitException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = AuthorizationLoginController.class)
public class AuthorizationLoginExceptionHandler {

    @ExceptionHandler(LoginRateLimitException.class)
    ResponseEntity<Void> rateLimited(LoginRateLimitException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.getRetryAfterSeconds()))
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class})
    ResponseEntity<Void> invalidRequest() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build();
    }
}
