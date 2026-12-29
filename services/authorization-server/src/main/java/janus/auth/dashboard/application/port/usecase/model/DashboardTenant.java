package janus.auth.dashboard.application.port.usecase.model;

import janus.common.tenancy.TenantRole;

import java.util.UUID;

public record DashboardTenant(UUID tenantId, UUID organizationId, String organizationName,
                               String tenantName, String environment, TenantRole role) {
}
