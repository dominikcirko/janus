package janus.identity.onboarding.application.port.usecase;

import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistration;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistrationInput;

public interface OrganizationOwnerRegistrationUseCase {

    OrganizationOwnerRegistration registerOwner(OrganizationOwnerRegistrationInput input);
}
