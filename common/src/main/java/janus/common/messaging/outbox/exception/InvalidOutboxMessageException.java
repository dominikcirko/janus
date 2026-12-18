package janus.common.messaging.outbox.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class InvalidOutboxMessageException extends JanusBaseException {

    public InvalidOutboxMessageException(String message) {
        super(message, "INVALID_OUTBOX_MESSAGE", HttpStatus.INTERNAL_SERVER_ERROR);
    }

    public InvalidOutboxMessageException(String message, Throwable cause) {
        super(message, cause, "INVALID_OUTBOX_MESSAGE", HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
