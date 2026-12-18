package janus.common.security.authorization;

import janus.common.security.authorization.exception.InsufficientScopeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ScopeAccessTest {

    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ScopeAccess scopeAccess = new ScopeAccess();

    @ParameterizedTest
    @EnumSource(JanusApiScope.class)
    void testWhenRequiredScopeGranted_thenAllowAccess(JanusApiScope scope) {
        var authentication = new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null,
                List.of(new SimpleGrantedAuthority("SCOPE_" + scope.value())));

        assertTrue(scopeAccess.require(authentication, scope));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SCOPE_users:write", "users:read", "SCOPE_USERS:READ", "ROLE_ADMIN", "ROLE_OWNER"})
    void testWhenRequiredScopeAbsent_thenRejectAccess(String authority) {
        var authentication = new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null,
                List.of(new SimpleGrantedAuthority(authority)));

        var exception = assertThrows(InsufficientScopeException.class,
                () -> scopeAccess.require(authentication, JanusApiScope.USERS_READ));

        assertEquals(JanusApiScope.USERS_READ, exception.getRequiredScope());
    }

    @Test
    void testWhenAuthoritiesEmpty_thenRejectAccess() {
        var authentication = new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null, List.of());

        var exception = assertThrows(InsufficientScopeException.class,
                () -> scopeAccess.require(authentication, JanusApiScope.PASSWORDS_RESET));

        assertEquals(JanusApiScope.PASSWORDS_RESET, exception.getRequiredScope());
    }

    @Test
    void testWhenAuthenticationMissing_thenDenyAccess() {
        assertFalse(scopeAccess.require(null, JanusApiScope.USERS_READ));
    }

    @Test
    void testWhenAuthenticationNotAuthenticated_thenDenyAccessDespiteScope() {
        var authentication = new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null,
                List.of(new SimpleGrantedAuthority("SCOPE_users:read")));
        authentication.setAuthenticated(false);

        assertFalse(scopeAccess.require(authentication, JanusApiScope.USERS_READ));
    }
}
