package janus.auth.oauth2.authorization.application.service;

import janus.common.security.authorization.JanusApiScope;
import janus.common.tenancy.TenantRole;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Defines which Janus API scopes an authenticated user may grant.
 * Callers supply the user's active tenant role and organization admin/owner status.
 */
@Service
public class UserScopePolicy {

    private static final Set<JanusApiScope> USER_SCOPES = Set.of(
            JanusApiScope.USERS_READ,
            JanusApiScope.USERS_WRITE,
            JanusApiScope.PASSWORDS_CHANGE,
            JanusApiScope.PASSWORDS_VERIFY
    );

    private static final Set<JanusApiScope> TENANT_ADMIN_SCOPES = Set.of(
            JanusApiScope.PASSWORDS_RESET,
            JanusApiScope.TENANTS_READ,
            JanusApiScope.TENANTS_WRITE,
            JanusApiScope.CLIENTS_WRITE
    );

    private static final Set<JanusApiScope> ORGANIZATION_ADMIN_SCOPES = Set.of(
            JanusApiScope.ORGANIZATIONS_READ,
            JanusApiScope.ORGANIZATIONS_WRITE,
            JanusApiScope.TENANTS_READ,
            JanusApiScope.TENANTS_WRITE
    );

    public Set<JanusApiScope> allowedScopes(Optional<TenantRole> tenantRole, boolean organizationAdministrator) {
        var scopes = EnumSet.copyOf(USER_SCOPES);
        if (tenantRole.filter(role -> role == TenantRole.ADMIN || role == TenantRole.OWNER).isPresent()) {
            scopes.addAll(TENANT_ADMIN_SCOPES);
        }
        if (organizationAdministrator) {
            scopes.addAll(ORGANIZATION_ADMIN_SCOPES);
        }
        return Set.copyOf(scopes);
    }
}
