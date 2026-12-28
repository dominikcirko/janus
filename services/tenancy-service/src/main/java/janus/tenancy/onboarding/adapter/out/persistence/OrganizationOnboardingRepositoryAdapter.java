package janus.tenancy.onboarding.adapter.out.persistence;

import janus.tenancy.onboarding.adapter.out.persistence.mapper.OrganizationOnboardingPersistenceMapper;
import janus.tenancy.onboarding.application.port.out.OrganizationOnboardingRepository;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class OrganizationOnboardingRepositoryAdapter implements OrganizationOnboardingRepository {

    private final JpaOrganizationOnboardingRepository repository;
    private final OrganizationOnboardingPersistenceMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<OrganizationOnboarding> findByIdForUpdate(UUID id) {
        return repository.findLockedById(id).map(mapper::toOnboarding);
    }

    @Override
    public OrganizationOnboarding save(OrganizationOnboarding onboarding) {
        return mapper.toOnboarding(repository.save(mapper.toEntity(onboarding)));
    }
}
