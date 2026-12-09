package janus.auth.registration.testdata;

import janus.auth.registration.adapter.in.web.dto.UserRegistrationRequest;
import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class UserRegistrationTestDataFactory {

    public static final UUID TEST_TENANT_ID = UUID.fromString("6ebcad47-893a-4b2c-ae69-b643636144e0");
    public static final UUID OTHER_TENANT_ID = UUID.fromString("479f9e94-4a75-44df-a973-209100a221a3");
    public static final UUID TEST_USER_ID = UUID.fromString("4492b280-e631-48bc-af84-1d442240a788");
    public static final String TEST_CLIENT_ID = "registration-client";
    public static final String TEST_EMAIL = "registrant@example.com";
    public static final String TEST_PASSWORD = "registration-password";
    private static final String DISPLAY_NAME = "Registration Display";
    private static final String GIVEN_NAME = "Given";
    private static final String FAMILY_NAME = "Family";
    private static final String PICTURE_URI = "https://pictures.example.com/registrant.png";
    private static final Map<String, Object> METADATA = Map.of(
            "preferences", Map.of("languages", List.of("en", "hr"), "notifications", true));

    private UserRegistrationTestDataFactory() {}

    public static UserRegistrationInput createValidInput() {
        return new UserRegistrationInput(TEST_EMAIL, TEST_PASSWORD, DISPLAY_NAME, GIVEN_NAME, FAMILY_NAME,
                PICTURE_URI, METADATA);
    }

    public static UserRegistrationInput createInputWithoutProfile() {
        return new UserRegistrationInput(TEST_EMAIL, TEST_PASSWORD, null, null, null, null, Map.of());
    }

    public static UserRegistrationInput createInputWithEmail(String email) {
        return new UserRegistrationInput(email, TEST_PASSWORD, DISPLAY_NAME, GIVEN_NAME, FAMILY_NAME,
                PICTURE_URI, METADATA);
    }

    public static UserRegistrationInput createInputWithPassword(String password) {
        return new UserRegistrationInput(TEST_EMAIL, password, DISPLAY_NAME, GIVEN_NAME, FAMILY_NAME,
                PICTURE_URI, METADATA);
    }

    public static UserRegistrationInput createInputWithMetadata(Map<String, Object> metadata) {
        return new UserRegistrationInput(TEST_EMAIL, TEST_PASSWORD, DISPLAY_NAME, GIVEN_NAME, FAMILY_NAME,
                PICTURE_URI, metadata);
    }

    public static UserRegistrationRequest createValidRequest() {
        return new UserRegistrationRequest(TEST_CLIENT_ID, TEST_EMAIL, TEST_PASSWORD, DISPLAY_NAME, GIVEN_NAME,
                FAMILY_NAME, PICTURE_URI, METADATA);
    }
}
