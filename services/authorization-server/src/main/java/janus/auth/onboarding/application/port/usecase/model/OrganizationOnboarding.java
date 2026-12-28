package janus.auth.onboarding.application.port.usecase.model;

import java.util.UUID;

public record OrganizationOnboarding(UUID requestId, UUID organizationId, UUID tenantId,
        UUID dashboardClientId, UUID ownerId, String issuer) {
}
