package janus.tenancy.onboarding.adapter.in.web.security;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.security.token.ServiceTokenAuthenticator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class OrganizationOnboardingAuthenticator {

    private final ServiceTokenAuthenticator authenticator;

    public OrganizationOnboardingAuthenticator(
            @Value("${janus.security.organization-onboarding-service-token}") String serviceToken) {
        if (serviceToken.isBlank()) {
            throw new InvalidConfigurationException(
                    "janus.security.organization-onboarding-service-token must not be blank");
        }
        this.authenticator = new ServiceTokenAuthenticator(serviceToken);
    }

    public boolean isAuthenticated(String authorization) {
        return authenticator.isAuthenticated(authorization);
    }
}
