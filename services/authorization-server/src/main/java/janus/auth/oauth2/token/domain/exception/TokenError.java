package janus.auth.oauth2.token.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * OAuth token-endpoint errors use HTTP 400, except client authentication failures,
 * for which Janus uses the permitted HTTP 401 response. When authentication was
 * attempted through the Authorization header, HTTP 401 is required and the HTTP
 * handler must include a WWW-Authenticate header matching that authentication scheme.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-5.2">RFC 6749, Section 5.2</a>
 */
public enum TokenError {
    INVALID_REQUEST("invalid_request", HttpStatus.BAD_REQUEST),
    INVALID_CLIENT("invalid_client", HttpStatus.UNAUTHORIZED),
    INVALID_GRANT("invalid_grant", HttpStatus.BAD_REQUEST),
    INVALID_SCOPE("invalid_scope", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED_CLIENT("unauthorized_client", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_GRANT_TYPE("unsupported_grant_type", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_TOKEN_TYPE("unsupported_token_type", HttpStatus.BAD_REQUEST);

    private final String value;
    private final HttpStatus httpStatus;

    TokenError(String value, HttpStatus httpStatus) {
        this.value = value;
        this.httpStatus = httpStatus;
    }

    public String value() {
        return value;
    }

    HttpStatus httpStatus() {
        return httpStatus;
    }
}
