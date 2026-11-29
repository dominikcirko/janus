package janus.common.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.serializer.SerializationException;

import java.util.UUID;
import java.util.function.Supplier;

@Slf4j
@RequiredArgsConstructor
public final class TenantIssuerCache {

    public static final String NAME = "tenantIssuers";

    private final Cache cache;

    public String getOrLoad(UUID tenantId, Supplier<String> lookup) {
        String key = tenantId.toString();
        String issuer;
        try {
            issuer = cache.get(key, String.class);
        } catch (DataAccessException | SerializationException ex) {
            log.warn("Tenant issuer cache read failed for {}; using tenancy service", tenantId, ex);
            return lookup.get();
        }
        if (issuer != null) {
            return issuer;
        }

        issuer = lookup.get();
        try {
            cache.put(key, issuer);
        } catch (DataAccessException | SerializationException ex) {
            log.warn("Tenant issuer cache write failed for {}", tenantId, ex);
        }
        return issuer;
    }

    public void evict(UUID tenantId) {
        try {
            cache.evict(tenantId.toString());
        } catch (DataAccessException | SerializationException ex) {
            log.warn("Tenant issuer cache invalidation failed for {}", tenantId, ex);
        }
    }
}
