package janus.tenancy.onboarding.application.port.usecase.model;

import janus.tenancy.tenant.domain.type.TenantEnvironment;

import java.net.URI;
import java.util.UUID;

public record OrganizationOnboardingInput(UUID requestId, String organizationName, String organizationSlug,
        String tenantName, String tenantSlug, TenantEnvironment environment, String ownerEmail, URI issuerBaseUrl) {
}
