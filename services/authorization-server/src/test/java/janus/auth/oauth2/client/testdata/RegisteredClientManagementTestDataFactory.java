package janus.auth.oauth2.client.testdata;

import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientMetadataOutput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientUpdateInput;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public final class RegisteredClientManagementTestDataFactory {

    public static final String CLIENT_ID = "dashboard-client";
    public static final String CLIENT_NAME = "Dashboard";
    public static final String CLIENT_URI = "https://client.example.test";
    public static final String CALLBACK = CLIENT_URI + "/callback";
    public static final String DESCRIPTION = "Dashboard application";
    public static final String SECRET_HASH = "stored-secret-hash";
    public static final String OPENID = "openid";
    public static final String PROFILE = "profile";
    public static final String SCOPE = OPENID + " " + PROFILE;
    public static final String UPDATED_NAME = "Updated dashboard";
    public static final String UPDATED_URI = "https://updated.example.test";
    public static final String UPDATED_CALLBACK = UPDATED_URI + "/callback?source=dashboard";
    public static final String UPDATED_DESCRIPTION = "Updated application";
    public static final Instant ISSUED_AT = Instant.parse("2026-12-01T10:00:00Z");
    public static final Instant SECRET_EXPIRES_AT = Instant.parse("2027-12-01T10:00:00Z");

    private RegisteredClientManagementTestDataFactory() {
    }

    public static RegisteredClient createClient(UUID id, UUID tenantId, String clientId, String name) {
        return RegisteredClient.builder()
                .id(id)
                .tenantId(tenantId)
                .clientIdIssuedAt(ISSUED_AT)
                .type(ClientType.CONFIDENTIAL)
                .redirectUris(Set.of(CALLBACK))
                .clientName(name)
                .clientId(clientId)
                .authenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .status(ClientStatus.DISABLED)
                .clientSecretHash(SECRET_HASH)
                .clientSecretExpiresAt(SECRET_EXPIRES_AT)
                .grantTypes(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN))
                .scopes(Set.of(PROFILE, OPENID))
                .responseTypes(Set.of(ResponseType.CODE))
                .clientUri(CLIENT_URI)
                .description(DESCRIPTION)
                .build();
    }

    public static RegisteredClientUpdateInput createMetadataUpdate() {
        return new RegisteredClientUpdateInput(Set.of(UPDATED_CALLBACK), UPDATED_NAME, UPDATED_URI,
                PROFILE + " " + OPENID + " " + PROFILE, UPDATED_DESCRIPTION);
    }

    public static RegisteredClientUpdateInput createUpdateWithoutOptionalMetadata() {
        return new RegisteredClientUpdateInput(Set.of(UPDATED_CALLBACK), null, null, null, null);
    }

    public static RegisteredClientMetadataOutput createMetadataOutput() {
        return new RegisteredClientMetadataOutput(CLIENT_ID, ClientType.CONFIDENTIAL, ClientStatus.DISABLED,
                Set.of(CALLBACK), ClientAuthenticationMethod.CLIENT_SECRET_BASIC,
                Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN), Set.of(ResponseType.CODE),
                CLIENT_NAME, CLIENT_URI, SCOPE, DESCRIPTION);
    }
}
