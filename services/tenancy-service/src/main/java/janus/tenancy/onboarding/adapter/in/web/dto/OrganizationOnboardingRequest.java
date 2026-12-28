package janus.tenancy.onboarding.adapter.in.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import janus.tenancy.tenant.domain.type.TenantEnvironment;

import java.net.URI;
import java.util.UUID;

public record OrganizationOnboardingRequest(
        @NotNull UUID requestId,
        @NotBlank String organizationName,
        @NotBlank String organizationSlug,
        @NotBlank String tenantName,
        @NotBlank String tenantSlug,
        @NotNull TenantEnvironment environment,
        @NotBlank @Email String ownerEmail,
        @NotNull URI issuerBaseUrl
) {
}
