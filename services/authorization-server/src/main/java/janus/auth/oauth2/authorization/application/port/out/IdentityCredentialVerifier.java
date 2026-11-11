package janus.auth.oauth2.authorization.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface IdentityCredentialVerifier {

    Optional<UUID> verify(UUID tenantId, String email, String password);
}
