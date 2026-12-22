package janus.common.security.authorization.exception;

import janus.common.exceptionhandler.JanusBaseException;
import janus.common.security.authorization.JanusApiScope;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public final class InsufficientScopeException extends JanusBaseException {

    private final JanusApiScope requiredScope;

    public InsufficientScopeException(JanusApiScope requiredScope) {
        super("Access token is missing required scope: " + requiredScope.value(),
                "INSUFFICIENT_SCOPE", HttpStatus.FORBIDDEN);
        this.requiredScope = requiredScope;
    }
}
