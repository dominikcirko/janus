package janus.common.security.authorization;

import janus.common.security.authorization.exception.InsufficientScopeException;
import org.springframework.security.core.Authentication;

/**
 * Requires the token's scope alongside the operation's role or ownership rules.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc9700#section-2.3">RFC 9700, Section 2.3</a>
 */
public final class ScopeAccess {

    public boolean require(Authentication authentication, JanusApiScope scope) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }

        String authority = "SCOPE_" + scope.value();
        if (authentication.getAuthorities().stream()
                .anyMatch(granted -> authority.equals(granted.getAuthority()))) {
            return true;
        }

        throw new InsufficientScopeException(scope);
    }
}
