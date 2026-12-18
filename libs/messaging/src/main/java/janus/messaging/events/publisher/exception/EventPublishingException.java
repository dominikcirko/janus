package janus.messaging.events.publisher.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class EventPublishingException extends JanusBaseException {

    public EventPublishingException(String message, Throwable cause) {
        super(message, cause, "EVENT_PUBLISHING_ERROR", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
