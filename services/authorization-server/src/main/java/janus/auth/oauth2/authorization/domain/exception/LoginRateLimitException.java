package janus.auth.oauth2.authorization.domain.exception;

import janus.common.exceptionhandler.JanusBaseException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public final class LoginRateLimitException extends JanusBaseException {

    private final long retryAfterSeconds;

    public LoginRateLimitException(long retryAfterSeconds) {
        super("Too many login attempts", "LOGIN_RATE_LIMITED", HttpStatus.TOO_MANY_REQUESTS);
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
