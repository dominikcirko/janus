package janus.tenancy.tenant.application.port.usecase.model;

import janus.common.tenancy.TenantRole;

import java.util.UUID;

public record AccessibleTenant(UUID tenantId, UUID organizationId, String organizationName,
                           String tenantName, String environment, TenantRole role) {
}
