package janus.tenancy.testdata;

import janus.common.tenancy.TenantRole;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;

import java.util.Map;
import java.util.UUID;

public final class MembershipAccountTestData {

    public static final UUID ORGANIZATION_ID = UUID.fromString("64d44ae5-75d2-48ea-8b66-101338f4c18b");
    public static final UUID TENANT_ID = UUID.fromString("ea72216d-f8f4-4a56-926c-50c31ae523cf");
    public static final UUID CALLER_ID = UUID.fromString("6b043f77-092f-44d5-aa3a-a9b46bf75f65");
    public static final UUID USER_ID = UUID.fromString("c1befa65-2bd6-4651-9ae0-c5e7db8bf76a");
    public static final UUID OTHER_USER_ID = UUID.fromString("55f15714-6336-4ea6-9069-b7d381cf96e2");
    public static final UUID MEMBERSHIP_ID = UUID.fromString("599fd140-3307-4634-9a7e-17fcb677bce4");
    public static final UUID OTHER_MEMBERSHIP_ID = UUID.fromString("b1457e96-6197-423a-b879-3e6acf732f1f");
    public static final UUID CALLER_MEMBERSHIP_ID = UUID.fromString("c506380b-3904-4618-95dc-1416a9c33a7f");
    public static final UUID SUSPENDED_USER_ID = UUID.fromString("a7c7c055-d73d-4274-9526-b02d16236ccd");
    public static final UUID SUSPENDED_MEMBERSHIP_ID = UUID.fromString("a1582f98-8049-41e6-ac95-32233ce67453");
    public static final String NAME = "Alex Member";
    public static final String EMAIL = "alex@example.test";
    public static final String PICTURE = "https://pictures.example.test/alex.png";
    public static final String OTHER_NAME = "Blair Member";
    public static final String OTHER_EMAIL = "blair@example.test";
    public static final String QUERY = " \u2003AlEx\u2003 ";
    public static final String STRIPPED_QUERY = "AlEx";
    public static final String QUERY_PARAMETER = "query";
    public static final String QUERY_PADDING = " ";
    public static final String EMPTY_JSON = "[]";
    public static final String ERROR_CODE_PATH = "$.error.errorCode";
    public static final String INVALID_REQUEST = "INVALID_REQUEST";
    public static final String INVALID_RESPONSE = "INVALID_SERVICE_RESPONSE";
    public static final String INSUFFICIENT_SCOPE = "INSUFFICIENT_SCOPE";
    public static final String CONFLICT = "RESOURCE_ALREADY_EXISTS";
    public static final String FAILURE_MESSAGE = "Account directory failure";
    public static final int MAX_QUERY_LENGTH = 320;
    public static final int EXCESS_QUERY_LENGTH = 321;
    public static final String QUERY_CHARACTER = "a";
    public static final Map<String, Object> METADATA = Map.of("team", "platform");
    public static final Map<String, Object> UPDATED_METADATA = Map.of("team", "security");
    public static final MemberAccount ACCOUNT = new MemberAccount(USER_ID, NAME, EMAIL, PICTURE, true);
    public static final MemberAccount INACTIVE_ACCOUNT = new MemberAccount(USER_ID, NAME, EMAIL, PICTURE, false);
    public static final MemberAccount OTHER_ACCOUNT = new MemberAccount(OTHER_USER_ID, OTHER_NAME, OTHER_EMAIL, null, false);

    private MembershipAccountTestData() {
    }

    public static OrganizationMembership organizationMembership(UUID id, UUID organizationId, UUID userId,
            OrganizationRole role) {
        return OrganizationMembership.builder().id(id).organizationId(organizationId).userId(userId).role(role).build();
    }

    public static TenantMembership tenantMembership(UUID id, UUID tenantId, UUID userId, TenantRole role,
            TenantMembershipStatus status) {
        return TenantMembership.builder().id(id).tenantId(tenantId).userId(userId).role(role).status(status)
                .metadata(METADATA).build();
    }
}
