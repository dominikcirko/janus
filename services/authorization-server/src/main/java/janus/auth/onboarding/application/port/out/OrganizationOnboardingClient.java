package janus.auth.onboarding.application.port.out;

import janus.auth.onboarding.application.port.usecase.model.OrganizationOnboarding;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;

import java.util.UUID;

public interface OrganizationOnboardingClient {

    OrganizationOnboarding begin(OrganizationRegistrationInput input);
    OrganizationOnboarding complete(UUID requestId, UUID ownerId);
}
