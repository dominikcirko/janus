package janus.common.exceptionhandler.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class RequestProcessingException extends JanusBaseException {

    public RequestProcessingException(String message, Throwable cause) {
        super(message, cause, "REQUEST_PROCESSING_ERROR", HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
