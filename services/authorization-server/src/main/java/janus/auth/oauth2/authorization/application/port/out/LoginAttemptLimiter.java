package janus.auth.oauth2.authorization.application.port.out;

import java.util.UUID;

public interface LoginAttemptLimiter {

    void checkAllowed(UUID tenantId, String email);
}
