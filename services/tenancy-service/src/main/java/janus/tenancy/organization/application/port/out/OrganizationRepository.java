package janus.tenancy.organization.application.port.out;

import janus.tenancy.organization.application.port.usecase.model.Organization;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationRepository {

    Organization save(Organization organization);
    Optional<Organization> findById(UUID id);
    Optional<Organization> findByIdForUpdate(UUID id);
    List<Organization> findAllByMemberUserId(UUID userId);
    List<Organization> findAll();
    boolean existsById(UUID id);
    boolean existsBySlug(String slug);
    void deleteById(UUID id);
}
