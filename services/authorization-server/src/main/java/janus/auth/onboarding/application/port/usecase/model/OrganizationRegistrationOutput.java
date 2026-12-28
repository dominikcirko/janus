package janus.auth.onboarding.application.port.usecase.model;

import java.util.UUID;

public record OrganizationRegistrationOutput(UUID organizationId, UUID tenantId, UUID ownerId,
        String clientId, String issuer) {
}
