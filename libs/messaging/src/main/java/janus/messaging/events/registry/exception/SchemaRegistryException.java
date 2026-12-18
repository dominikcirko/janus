package janus.messaging.events.registry.exception;

import janus.common.exceptionhandler.JanusBaseException;
import org.springframework.http.HttpStatus;

public final class SchemaRegistryException extends JanusBaseException {

    public SchemaRegistryException(String message, Throwable cause) {
        super(message, cause, "SCHEMA_REGISTRY_ERROR", HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
