package janus.tenancy.onboarding.application.port.out;

import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationOnboardingRepository {

    Optional<OrganizationOnboarding> findByIdForUpdate(UUID id);
    OrganizationOnboarding save(OrganizationOnboarding onboarding);
}
