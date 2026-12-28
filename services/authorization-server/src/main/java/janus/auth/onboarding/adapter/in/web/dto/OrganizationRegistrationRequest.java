package janus.auth.onboarding.adapter.in.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record OrganizationRegistrationRequest(
        @NotNull UUID requestId,
        @NotBlank String organizationName,
        @NotBlank String organizationSlug,
        @NotBlank String tenantName,
        @NotBlank String tenantSlug,
        @NotBlank @Email String email,
        @NotBlank String password,
        String displayName
) {
}
