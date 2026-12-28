package janus.tenancy.onboarding.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import janus.tenancy.onboarding.adapter.out.persistence.entity.OrganizationOnboardingEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

public interface JpaOrganizationOnboardingRepository extends JpaRepository<OrganizationOnboardingEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OrganizationOnboardingEntity> findLockedById(UUID id);
}
