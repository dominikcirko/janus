package janus.tenancy.onboarding.application.port.usecase.model;

import janus.tenancy.tenant.domain.type.TenantEnvironment;
import lombok.Builder;

import java.util.UUID;

@Builder(toBuilder = true)
public record OrganizationOnboarding(
        UUID id,
        UUID organizationId,
        UUID tenantId,
        UUID consoleClientId,
        UUID ownerId,
        String organizationName,
        String organizationSlug,
        String tenantName,
        String tenantSlug,
        TenantEnvironment environment,
        String ownerEmail,
        String issuer
) {
}
