package janus.auth.onboarding.application.port.out;

import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;

import java.util.UUID;

public interface OrganizationOwnerRegistrar {

    UUID register(UUID tenantId, OrganizationRegistrationInput input);
}
