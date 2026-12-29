package janus.auth.dashboard.adapter.in.web.dto;

import janus.common.tenancy.TenantRole;

import java.util.UUID;

public record DashboardTenantResponse(UUID tenantId, UUID organizationId, String organizationName,
                                       String tenantName, String environment, TenantRole role) {
}
