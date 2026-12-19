package janus.logging.log.adapter.in.web.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class LogEntryReadException extends JanusBaseException {

    public LogEntryReadException(String eventId, Throwable cause) {
        super("Could not decode stored log entry " + eventId, cause, "LOG_ENTRY_READ_FAILED",
                HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
