package janus.auth.onboarding.adapter.out.http.dto;

import java.net.URI;
import java.util.UUID;

public record OrganizationOnboardingRequest(UUID requestId, String organizationName, String organizationSlug,
        String tenantName, String tenantSlug, String environment, String ownerEmail, URI issuerBaseUrl) {
}
