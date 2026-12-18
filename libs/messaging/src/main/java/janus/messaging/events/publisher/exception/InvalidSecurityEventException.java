package janus.messaging.events.publisher.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class InvalidSecurityEventException extends JanusBaseException {

    public InvalidSecurityEventException(String message) {
        super(message, "INVALID_SECURITY_EVENT", HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
