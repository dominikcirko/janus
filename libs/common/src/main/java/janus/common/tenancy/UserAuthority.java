package janus.common.tenancy;

import java.util.Optional;

public record UserAuthority(
        Optional<TenantRole> tenantRole,
        boolean organizationAdministrator,
        boolean organizationCreator
) {
}
