package janus.auth.oauth2.token.application.port.out;

import java.util.UUID;

@FunctionalInterface
public interface TenantAccessVerifier {

    boolean hasAccess(UUID tenantId, UUID userId);
}
