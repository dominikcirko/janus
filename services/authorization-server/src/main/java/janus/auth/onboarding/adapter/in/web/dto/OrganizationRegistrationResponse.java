package janus.auth.onboarding.adapter.in.web.dto;

import java.util.UUID;

public record OrganizationRegistrationResponse(UUID organizationId, UUID tenantId, UUID ownerId,
        String clientId, String issuer) {
}
