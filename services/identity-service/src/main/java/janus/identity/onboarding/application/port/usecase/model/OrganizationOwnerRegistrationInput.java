package janus.identity.onboarding.application.port.usecase.model;

import java.util.UUID;

public record OrganizationOwnerRegistrationInput(UUID requestId, String email, String password, String displayName) {
}
