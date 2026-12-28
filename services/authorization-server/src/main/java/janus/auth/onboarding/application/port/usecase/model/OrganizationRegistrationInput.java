package janus.auth.onboarding.application.port.usecase.model;

import java.util.UUID;

public record OrganizationRegistrationInput(UUID requestId, String organizationName, String organizationSlug,
        String tenantName, String tenantSlug, String email, String password, String displayName) {
}
