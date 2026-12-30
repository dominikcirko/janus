package janus.identity.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.UUID;

@ConfigurationProperties(prefix = "janus.dashboard")
public record DashboardAccountProperties(UUID accountTenantId) {

    public DashboardAccountProperties {
        if (accountTenantId == null) {
            throw new InvalidConfigurationException("janus.dashboard.account-tenant-id must be configured");
        }
    }
}
