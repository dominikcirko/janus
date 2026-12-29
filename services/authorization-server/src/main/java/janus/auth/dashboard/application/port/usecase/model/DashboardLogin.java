package janus.auth.dashboard.application.port.usecase.model;

import java.util.UUID;

public record DashboardLogin(UUID tenantId, String clientId, String issuer) {
}
