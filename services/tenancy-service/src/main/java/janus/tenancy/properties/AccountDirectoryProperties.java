package janus.tenancy.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "janus.accounts")
public record AccountDirectoryProperties(URI serviceUrl) {

    public AccountDirectoryProperties {
        if (serviceUrl == null || serviceUrl.getHost() == null
                || !("http".equalsIgnoreCase(serviceUrl.getScheme())
                || "https".equalsIgnoreCase(serviceUrl.getScheme()))
                || serviceUrl.getUserInfo() != null || serviceUrl.getQuery() != null
                || serviceUrl.getFragment() != null) {
            throw new InvalidConfigurationException("janus.accounts.service-url must be an HTTP or HTTPS service URL");
        }
    }
}
