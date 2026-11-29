package janus.auth.oauth2.token.application.port.out;

import java.util.UUID;

public interface TenantIssuerLookup {
    String getIssuer(UUID tenantId);
}
