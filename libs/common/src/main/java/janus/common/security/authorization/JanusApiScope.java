package janus.common.security.authorization;

import com.fasterxml.jackson.annotation.JsonValue;

public enum JanusApiScope {
    USERS_READ("users:read"),
    USERS_WRITE("users:write"),
    PASSWORDS_CHANGE("passwords:change"),
    PASSWORDS_VERIFY("passwords:verify"),
    PASSWORDS_RESET("passwords:reset"),
    ORGANIZATIONS_CREATE("organizations:create"),
    ORGANIZATIONS_READ("organizations:read"),
    ORGANIZATIONS_WRITE("organizations:write"),
    TENANTS_READ("tenants:read"),
    TENANTS_WRITE("tenants:write"),
    CLIENTS_READ("clients:read"),
    CLIENTS_WRITE("clients:write"),
    LOGS_READ("logs:read");

    private final String value;

    JanusApiScope(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }
}
