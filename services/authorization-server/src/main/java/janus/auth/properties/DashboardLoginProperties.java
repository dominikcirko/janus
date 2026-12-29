package janus.auth.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "janus.dashboard")
public record DashboardLoginProperties(String clientId) {

    public static final String ACCESS_SCOPE = "dashboard:access";

    public DashboardLoginProperties {
        if (clientId == null || clientId.isBlank()) {
            throw new InvalidConfigurationException("janus.dashboard.client-id must be configured");
        }
    }
}
