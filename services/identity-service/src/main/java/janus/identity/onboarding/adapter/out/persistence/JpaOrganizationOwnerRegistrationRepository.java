package janus.identity.onboarding.adapter.out.persistence;

import janus.identity.onboarding.adapter.out.persistence.entity.OrganizationOwnerRegistrationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JpaOrganizationOwnerRegistrationRepository
        extends JpaRepository<OrganizationOwnerRegistrationEntity, UUID> {

    Optional<OrganizationOwnerRegistrationEntity> findRegistrationById(UUID id);
}
