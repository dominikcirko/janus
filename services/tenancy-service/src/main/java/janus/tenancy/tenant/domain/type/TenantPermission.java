package janus.tenancy.tenant.domain.type;

import janus.common.tenancy.TenantRole;

public enum TenantPermission {
    MANAGE_CLIENTS,
    MANAGE_MEMBERS,
    MANAGE_SETTINGS,
    DELETE_TENANT;

    public boolean isGrantedTo(TenantRole role) {
        return role == TenantRole.OWNER
                || (role == TenantRole.ADMIN && (this == MANAGE_CLIENTS
                || this == MANAGE_MEMBERS || this == MANAGE_SETTINGS));
    }
}
