package janus.identity.onboarding.adapter.out.persistence;

import jakarta.persistence.EntityManager;
import janus.identity.onboarding.adapter.out.persistence.mapper.OrganizationOwnerRegistrationPersistenceMapper;
import janus.identity.onboarding.application.port.out.OrganizationOwnerRegistrationRepository;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class OrganizationOwnerRegistrationRepositoryAdapter implements OrganizationOwnerRegistrationRepository {

    private final JpaOrganizationOwnerRegistrationRepository repository;
    private final OrganizationOwnerRegistrationPersistenceMapper mapper;
    private final EntityManager entityManager;

    @Override
    public Optional<OrganizationOwnerRegistration> findById(UUID id) {
        return repository.findRegistrationById(id).map(mapper::toRegistration);
    }

    @Override
    public void create(OrganizationOwnerRegistration registration) {
        entityManager.persist(mapper.toEntity(registration));
    }
}
