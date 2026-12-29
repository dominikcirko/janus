package janus.auth.dashboard.application.port.usecase;

import janus.auth.dashboard.application.port.usecase.model.DashboardTenant;

import java.util.List;

public interface DashboardTenantUseCase {

    List<DashboardTenant> getTenants();
}
