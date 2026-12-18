package janus.common.tenancy.dto;

import janus.common.tenancy.TenantRole;

public record UserAuthorityResponse(
        TenantRole tenantRole,
        Boolean organizationAdministrator,
        Boolean organizationCreator
) {
}
