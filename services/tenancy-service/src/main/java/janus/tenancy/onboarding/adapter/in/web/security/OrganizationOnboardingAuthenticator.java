package janus.tenancy.onboarding.adapter.in.web.security;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Service
public class OrganizationOnboardingAuthenticator {

    private static final String BEARER_PREFIX = "Bearer ";

    private final byte[] serviceToken;

    public OrganizationOnboardingAuthenticator(
            @Value("${janus.security.organization-onboarding-service-token}") String serviceToken) {
        if (serviceToken.isBlank()) {
            throw new InvalidConfigurationException(
                    "janus.security.organization-onboarding-service-token must not be blank");
        }
        this.serviceToken = serviceToken.strip().getBytes(StandardCharsets.UTF_8);
    }

    public boolean isAuthenticated(String authorization) {
        if (authorization == null
                || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return false;
        }
        byte[] presentedToken = authorization.substring(BEARER_PREFIX.length())
                .stripLeading()
                .getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(serviceToken, presentedToken);
    }
}
