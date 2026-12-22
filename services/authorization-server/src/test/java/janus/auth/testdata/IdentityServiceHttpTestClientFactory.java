package janus.auth.testdata;

import janus.auth.config.IdentityServiceClientConfig;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.web.client.RestClient;

import java.util.UUID;

public final class IdentityServiceHttpTestClientFactory {

    public static final String TEST_BASE_URL = "http://identity.example.com";
    public static final String TEST_SERVICE_TOKEN = "identity-service-test-token";
    public static final String TEST_AUTHORIZATION = "Bearer " + TEST_SERVICE_TOKEN;
    public static final UUID TEST_TENANT_ID = UUID.fromString("a9f464f9-b07f-466a-9472-5127b70114af");
    public static final UUID OTHER_TENANT_ID = UUID.fromString("363955e6-39c9-471d-91da-d8d2b58a459d");
    public static final UUID TEST_USER_ID = UUID.fromString("abf1fe15-b809-4efb-91ef-fdd0002f32aa");
    public static final UUID OTHER_USER_ID = UUID.fromString("9d8fabf7-10c8-4af6-8783-fdca844e6fc4");
    public static final String TEST_EMAIL = "user+registration@example.com";
    public static final String TEST_PASSWORD = "P@ssword+with&symbols";

    private static final String IDENTITY_CLIENT_BEAN_NAME = "identityServiceRestClient";
    private static final String PROPERTY_PADDING = " ";

    private IdentityServiceHttpTestClientFactory() {
    }

    @SuppressWarnings("java:S1612")
    public static RestClient createConfiguredIdentityServiceClient() {
        try (var context = new AnnotationConfigApplicationContext()) {
            TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                    "janus.security.identity-service-url= " + TEST_BASE_URL + PROPERTY_PADDING,
                    "janus.security.credential-verification-service-token= " + TEST_SERVICE_TOKEN + PROPERTY_PADDING);
            context.registerBean(RestClient.Builder.class, () -> RestClient.builder());
            context.register(IdentityServiceClientConfig.class);
            context.refresh();
            return context.getBean(IDENTITY_CLIENT_BEAN_NAME, RestClient.class);
        }
    }
}
