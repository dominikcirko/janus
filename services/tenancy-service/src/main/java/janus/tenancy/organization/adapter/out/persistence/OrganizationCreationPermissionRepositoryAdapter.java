package janus.tenancy.organization.adapter.out.persistence;

import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationCreationPermissionEntity;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class OrganizationCreationPermissionRepositoryAdapter implements OrganizationCreationPermissionRepository {

    private final JpaOrganizationCreationPermissionRepository repository;

    @Override
    @Transactional
    public void grant(UUID userId) {
        var entity = OrganizationCreationPermissionEntity.builder()
                .id(userId)
                .build();
        repository.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByUserId(UUID userId) {
        return repository.existsById(userId);
    }
}
