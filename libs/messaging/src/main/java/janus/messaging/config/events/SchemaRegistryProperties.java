package janus.messaging.config.events;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "janus.schema.registry")
public record SchemaRegistryProperties(URI url) {

    public SchemaRegistryProperties {
        if (url == null || url.getHost() == null || url.getUserInfo() != null
                || url.getRawQuery() != null || url.getRawFragment() != null
                || !("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))) {
            throw new InvalidConfigurationException(
                    "janus.schema.registry.url must be an absolute HTTP or HTTPS URL without credentials, query or fragment");
        }
    }
}
