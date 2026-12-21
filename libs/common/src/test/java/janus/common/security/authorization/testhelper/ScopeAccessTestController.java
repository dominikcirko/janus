package janus.common.security.authorization.testhelper;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class ScopeAccessTestController {

    public static final String PATH = "/test-scopes";
    public static final String PROFILE_ENDPOINT = PATH + "/users/{userId}";
    public static final String PASSWORD_RESET_ENDPOINT = PATH + "/users/{userId}/password/reset";

    @GetMapping(PROFILE_ENDPOINT)
    @PreAuthorize("@scopeAccess.require(authentication, 'USERS_READ') and "
            + "(hasAnyRole('ADMIN', 'OWNER') or #userId.toString() == authentication.name)")
    public String getProfile(@PathVariable UUID userId) {
        return userId.toString();
    }

    @PostMapping(PASSWORD_RESET_ENDPOINT)
    @PreAuthorize("@scopeAccess.require(authentication, 'PASSWORDS_RESET') and hasAnyRole('ADMIN', 'OWNER')")
    public void resetPassword(@PathVariable UUID userId) {
        // Tests call this endpoint to check that the reset scope and ADMIN or OWNER role are required.
        // The body is empty because these tests check permissions without changing a password.
    }
}
