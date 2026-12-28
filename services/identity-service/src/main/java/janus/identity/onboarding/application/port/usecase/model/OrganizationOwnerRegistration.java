package janus.identity.onboarding.application.port.usecase.model;

import java.util.UUID;

public record OrganizationOwnerRegistration(UUID id, UUID userId, String email, String displayName) {
}
