package janus.common.messaging.outbox.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class OutboxPersistenceException extends JanusBaseException {

    public OutboxPersistenceException(String message, Throwable cause) {
        super(message, cause, "OUTBOX_PERSISTENCE_ERROR", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
