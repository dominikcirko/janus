package janus.common.tenancy;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum TenantRole {
    OWNER,
    ADMIN,
    MEMBER;

    /**
     * Prevents JSON numbers from selecting a role by its position in the enum.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static TenantRole fromJson(String value) {
        return TenantRole.valueOf(value);
    }
}
