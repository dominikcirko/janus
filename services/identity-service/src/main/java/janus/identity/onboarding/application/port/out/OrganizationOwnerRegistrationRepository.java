package janus.identity.onboarding.application.port.out;

import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistration;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationOwnerRegistrationRepository {

    Optional<OrganizationOwnerRegistration> findById(UUID id);
    void create(OrganizationOwnerRegistration registration);
}
