package janus.tenancy.tenant.adapter.out.cache;

import janus.common.cache.TenantIssuerCache;
import janus.tenancy.tenant.application.port.out.TenantIssuerCacheInvalidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class RedisTenantIssuerCacheInvalidator implements TenantIssuerCacheInvalidator {

    private final TenantIssuerCache issuerCache;

    @Override
    public void invalidate(UUID tenantId) {
        // evict after commit so a rolled-back deletion does not invalidate the cache
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                issuerCache.evict(tenantId);
            }
        });
    }
}
