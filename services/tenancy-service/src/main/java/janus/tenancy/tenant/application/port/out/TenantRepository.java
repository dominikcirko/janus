package janus.tenancy.tenant.application.port.out;

import janus.tenancy.tenant.application.port.usecase.model.Tenant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantRepository {

    Tenant save(Tenant tenant);
    Optional<Tenant> findById(UUID id);

    /**
     * Locks the tenant until the current transaction ends.
     * Membership changes use this lock to protect the last active owner.
     */
    Optional<Tenant> findByIdForUpdate(UUID id);
    Optional<String> findIssuerById(UUID id);
    Optional<UUID> findOrganizationIdById(UUID id);
    List<Tenant> findAllByOrganizationId(UUID organizationId);
    boolean existsById(UUID id);
    boolean existsByOrganizationIdAndSlug(UUID organizationId, String slug);
    boolean existsByIssuer(String issuer);
    void deleteById(UUID id);
}
