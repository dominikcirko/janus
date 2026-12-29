package janus.auth.dashboard.application.port.usecase;

import janus.auth.dashboard.application.port.usecase.model.DashboardTenant;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;

import java.util.List;
import java.util.UUID;

public interface DashboardTenantUseCase {

    List<DashboardTenant> getTenants();
    TokenOutput selectTenant(UUID tenantId);
}
