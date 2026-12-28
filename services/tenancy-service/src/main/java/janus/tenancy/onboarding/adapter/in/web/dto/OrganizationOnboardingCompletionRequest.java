package janus.tenancy.onboarding.adapter.in.web.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record OrganizationOnboardingCompletionRequest(@NotNull UUID ownerId) {
}
