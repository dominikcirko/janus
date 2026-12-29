package janus.auth.dashboard.application.service;

import janus.auth.dashboard.application.port.out.DashboardTenantLookup;
import janus.auth.dashboard.application.port.usecase.DashboardLoginUseCase;
import janus.auth.dashboard.application.port.usecase.DashboardTenantUseCase;
import janus.auth.dashboard.application.port.usecase.model.DashboardTenant;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.security.token.VerifiedAccessToken;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardTenantService implements DashboardTenantUseCase {

    private final DashboardLoginUseCase dashboardLogin;
    private final DashboardTenantLookup tenants;

    @Override
    public List<DashboardTenant> getTenants() {
        return tenants.findByUserId(currentUserId());
    }

    private UUID currentUserId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UUID userId)
                || !(authentication.getDetails() instanceof VerifiedAccessToken token)
                || !token.scopes().contains(DashboardLoginService.ACCESS_SCOPE)) {
            throw new ForbiddenException("A dashboard login is required");
        }
        var login = dashboardLogin.getLogin();
        if (!login.clientId().equals(token.clientId()) || !login.tenantId().equals(token.tenantId())) {
            throw new ForbiddenException("A dashboard login is required");
        }
        return userId;
    }
}
