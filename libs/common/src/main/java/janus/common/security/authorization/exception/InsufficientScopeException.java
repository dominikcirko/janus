package janus.common.security.authorization.exception;

import janus.common.security.authorization.JanusApiScope;
import lombok.Getter;
import org.springframework.security.authorization.AuthorizationDeniedException;

@Getter
public final class InsufficientScopeException extends AuthorizationDeniedException {

    private final JanusApiScope requiredScope;

    public InsufficientScopeException(JanusApiScope requiredScope) {
        super("Access token is missing required scope: " + requiredScope.value());
        this.requiredScope = requiredScope;
    }
}
