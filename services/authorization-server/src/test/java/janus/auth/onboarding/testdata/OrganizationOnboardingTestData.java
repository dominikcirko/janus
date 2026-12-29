package janus.auth.onboarding.testdata;

import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;
import janus.auth.properties.OrganizationOnboardingProperties;

import java.net.URI;
import java.util.UUID;

public final class OrganizationOnboardingTestData {

    public static final String BASE_URL = "http://onboarding.example.test";
    public static final String ISSUER = "https://janus.example.test/tenants/company";
    public static final String ISSUER_BASE = "https://janus.example.test";
    public static final String CALLBACK = "https://dashboard.example.test/auth/callback";
    public static final String ENVIRONMENT = "DEVELOPMENT";
    public static final String SERVICE_TOKEN = "onboarding-contract-token";
    public static final String AUTHORIZATION = "Bearer " + SERVICE_TOKEN;
    public static final UUID REQUEST_ID = UUID.fromString("00000000-0000-0000-0000-000000000101");
    public static final UUID ORGANIZATION_ID = UUID.fromString("00000000-0000-0000-0000-000000000102");
    public static final UUID TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000103");
    public static final UUID CLIENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000104");
    public static final UUID OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000105");
    public static final String ORGANIZATION_NAME = "Contract company";
    public static final String ORGANIZATION_SLUG = "contract-company";
    public static final String TENANT_NAME = "Development tenant";
    public static final String TENANT_SLUG = "development";
    public static final String EMAIL = "owner@example.test";
    public static final String PASSWORD = "test-password+with&symbols";
    public static final String DISPLAY_NAME = "Company owner";
    private static final String JSON_QUOTE = "\"";

    private OrganizationOnboardingTestData() {
    }

    public static OrganizationRegistrationInput input() {
        return new OrganizationRegistrationInput(REQUEST_ID, ORGANIZATION_NAME, ORGANIZATION_SLUG,
                TENANT_NAME, TENANT_SLUG, EMAIL, PASSWORD, DISPLAY_NAME);
    }

    public static OrganizationOnboardingProperties properties() {
        return new OrganizationOnboardingProperties(URI.create(ISSUER_BASE), URI.create(CALLBACK), ENVIRONMENT);
    }

    public static String response(UUID ownerId) {
        return """
                {"id":"%s","organizationId":"%s","tenantId":"%s","consoleClientId":"%s",
                 "ownerId":%s,"issuer":"%s"}
                """.formatted(REQUEST_ID, ORGANIZATION_ID, TENANT_ID, CLIENT_ID,
                ownerId == null ? "null" : JSON_QUOTE + ownerId + JSON_QUOTE, ISSUER);
    }
}
