package janus.common.config.cache;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "janus.cache")
public record RedisCacheProperties(String namespace, Duration tenantIssuerTtl) {
    public RedisCacheProperties {
        if (namespace == null || namespace.isBlank()) {
            throw new InvalidConfigurationException("janus.cache.namespace must be configured");
        }
        if (tenantIssuerTtl == null || tenantIssuerTtl.toMillis() <= 0) {
            throw new InvalidConfigurationException("janus.cache.tenant-issuer-ttl must be at least one millisecond");
        }
    }
}
