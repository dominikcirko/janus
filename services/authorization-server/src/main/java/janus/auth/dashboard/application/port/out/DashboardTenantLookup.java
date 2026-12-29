package janus.auth.dashboard.application.port.out;

import janus.auth.dashboard.application.port.usecase.model.DashboardTenant;

import java.util.List;
import java.util.UUID;

public interface DashboardTenantLookup {

    List<DashboardTenant> findByUserId(UUID userId);
}
