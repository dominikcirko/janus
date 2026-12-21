package janus.logging.log.application.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class LogStreamOverflowException extends JanusBaseException {

    public LogStreamOverflowException() {
        super("Live log connection closed because its buffer filled. Reconnect and check log history for missed events.",
                "LOG_STREAM_OVERFLOW", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
