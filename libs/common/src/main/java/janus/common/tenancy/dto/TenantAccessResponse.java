package janus.common.tenancy.dto;

import janus.common.tenancy.TenantRole;

import java.util.UUID;

public record TenantAccessResponse(UUID tenantId, UUID organizationId, String organizationName,
                                   String tenantName, String environment, TenantRole role) {
}
