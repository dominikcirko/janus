package janus.identity.onboarding.adapter.in.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record OrganizationOwnerRegistrationRequest(
        @NotNull UUID requestId,
        @NotNull UUID tenantId,
        @NotBlank @Email String email,
        @NotBlank String password,
        String displayName
) {
}
