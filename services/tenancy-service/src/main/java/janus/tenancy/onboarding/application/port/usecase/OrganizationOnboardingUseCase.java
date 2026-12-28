package janus.tenancy.onboarding.application.port.usecase;

import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboardingInput;

import java.util.UUID;

public interface OrganizationOnboardingUseCase {

    OrganizationOnboarding begin(OrganizationOnboardingInput input);
    OrganizationOnboarding complete(UUID requestId, UUID ownerId);
}
