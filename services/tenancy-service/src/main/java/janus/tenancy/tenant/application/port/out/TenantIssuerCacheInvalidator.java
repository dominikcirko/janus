package janus.tenancy.tenant.application.port.out;

import java.util.UUID;

public interface TenantIssuerCacheInvalidator {
    void invalidate(UUID tenantId);
}
