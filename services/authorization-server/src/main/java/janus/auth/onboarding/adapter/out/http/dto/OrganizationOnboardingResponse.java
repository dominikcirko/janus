package janus.auth.onboarding.adapter.out.http.dto;

import java.util.UUID;

public record OrganizationOnboardingResponse(UUID id, UUID organizationId, UUID tenantId,
        UUID consoleClientId, UUID ownerId, String issuer) {
}
