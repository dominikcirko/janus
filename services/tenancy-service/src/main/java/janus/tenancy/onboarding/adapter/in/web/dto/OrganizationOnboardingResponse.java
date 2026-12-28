package janus.tenancy.onboarding.adapter.in.web.dto;

import java.util.UUID;

public record OrganizationOnboardingResponse(
        UUID id,
        UUID organizationId,
        UUID tenantId,
        UUID consoleClientId,
        UUID ownerId,
        String issuer
) {
}
