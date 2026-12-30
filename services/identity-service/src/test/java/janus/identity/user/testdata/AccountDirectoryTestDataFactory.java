package janus.identity.user.testdata;

import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.domain.type.UserStatus;

import java.util.Map;
import java.util.UUID;

public final class AccountDirectoryTestDataFactory {

    public static final String EMAIL = "member@example.test";
    public static final String DISPLAY_NAME = "Member";
    public static final String PICTURE_URI = "https://pictures.example.test/member.png";
    public static final String GIVEN_NAME = "Private given name";
    public static final String FAMILY_NAME = "Private family name";
    public static final Map<String, Object> USER_METADATA = Map.of("department", "private department");
    public static final Map<String, Object> SYSTEM_METADATA = Map.of("source", "private system value");

    private AccountDirectoryTestDataFactory() {
    }

    public static User createAccount(UUID id, UserStatus status, String email, String name) {
        return User.builder().id(id).status(status).email(email).emailVerified(true)
                .displayName(name).givenName(GIVEN_NAME).familyName(FAMILY_NAME).pictureUri(PICTURE_URI)
                .userMetadata(USER_METADATA).systemMetadata(SYSTEM_METADATA).build();
    }
}
