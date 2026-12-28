package janus.auth.onboarding.application.port.usecase;

import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationOutput;

public interface OrganizationRegistrationUseCase {

    OrganizationRegistrationOutput register(OrganizationRegistrationInput input);
}
