package janus.auth.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.util.Set;

@ConfigurationProperties(prefix = "janus.onboarding")
public record OrganizationOnboardingProperties(URI issuerBaseUrl, URI dashboardRedirectUri, String tenantEnvironment) {

    private static final Set<String> TENANT_ENVIRONMENTS = Set.of("DEVELOPMENT", "STAGING", "PRODUCTION");

    public OrganizationOnboardingProperties {
        requireWebUri(issuerBaseUrl, "issuer-base-url");
        requireWebUri(dashboardRedirectUri, "dashboard-redirect-uri");
        if (tenantEnvironment == null || !TENANT_ENVIRONMENTS.contains(tenantEnvironment)) {
            throw new InvalidConfigurationException(
                    "janus.onboarding.tenant-environment must be DEVELOPMENT, STAGING or PRODUCTION");
        }
    }

    private static void requireWebUri(URI uri, String name) {
        if (uri == null || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
            throw new InvalidConfigurationException("janus.onboarding." + name
                    + " must be an absolute HTTP or HTTPS URL without user info, query or fragment");
        }
    }
}
