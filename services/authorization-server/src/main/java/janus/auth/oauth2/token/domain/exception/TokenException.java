package janus.auth.oauth2.token.domain.exception;

import janus.common.exceptionhandler.JanusBaseException;

public final class TokenException extends JanusBaseException {
    public TokenException(TokenError error, String message) {
        super(message, error.value(), error.httpStatus());
    }
}
