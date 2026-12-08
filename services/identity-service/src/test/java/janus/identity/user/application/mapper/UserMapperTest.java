package janus.identity.user.application.mapper;

import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.application.port.usecase.model.UserUpdateInput;
import janus.identity.user.domain.type.UserStatus;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Stream;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UserMapperTest {

    private static final String UNNORMALIZED_EMAIL = " User@Example.COM ";

    private final UserMapper mapper = Mappers.getMapper(UserMapper.class);

    @Test
    void testWhenUserInputValid_thenUseNormalizedEmailAndReturnPendingUser() {
        var input = UserTestDataFactory.createInputWithEmail(UNNORMALIZED_EMAIL);

        var result = mapper.toUser(input, TEST_EMAIL);

        assertNull(result.getId());
        assertEquals(UserStatus.PENDING_ACTIVATION, result.getStatus());
        assertEquals(TEST_EMAIL, result.getEmail());
        assertFalse(result.isEmailVerified());
        assertEquals(input.displayName(), result.getDisplayName());
        assertEquals(input.givenName(), result.getGivenName());
        assertEquals(input.familyName(), result.getFamilyName());
        assertEquals(input.pictureUri(), result.getPictureUri());
        assertEquals(input.userMetadata(), result.getUserMetadata());
        assertTrue(result.getSystemMetadata().isEmpty());
    }

    @ParameterizedTest
    @MethodSource("existingUsers")
    void testWhenUserUpdateValid_thenReplaceProfileAndPreserveAccountFields(User user) {
        var input = UserTestDataFactory.createValidUpdateInput();

        var result = mapper.toUpdatedUser(user, input);

        assertEquals(user.getId(), result.getId());
        assertEquals(user.getStatus(), result.getStatus());
        assertEquals(user.getEmail(), result.getEmail());
        assertEquals(user.isEmailVerified(), result.isEmailVerified());
        assertEquals(input.displayName(), result.getDisplayName());
        assertEquals(input.givenName(), result.getGivenName());
        assertEquals(input.familyName(), result.getFamilyName());
        assertEquals(input.pictureUri(), result.getPictureUri());
        assertEquals(input.userMetadata(), result.getUserMetadata());
        assertEquals(user.getSystemMetadata(), result.getSystemMetadata());
    }

    @Test
    void testWhenProfileFieldsCleared_thenKeepAccountFieldsAndReplaceMetadata() {
        var user = UserTestDataFactory.createActiveUser(TEST_USER_ID);
        var input = new UserUpdateInput(null, null, null, null, Map.of());

        var result = mapper.toUpdatedUser(user, input);

        assertNull(result.getDisplayName());
        assertNull(result.getGivenName());
        assertNull(result.getFamilyName());
        assertNull(result.getPictureUri());
        assertTrue(result.getUserMetadata().isEmpty());
        assertEquals(user.getId(), result.getId());
        assertEquals(user.getStatus(), result.getStatus());
        assertEquals(user.getEmail(), result.getEmail());
        assertEquals(user.isEmailVerified(), result.isEmailVerified());
        assertEquals(user.getSystemMetadata(), result.getSystemMetadata());
    }

    @ParameterizedTest
    @MethodSource("statusChanges")
    void testWhenUserStatusChanges_thenPreserveAllOtherFields(User user, UserStatus status) {
        var result = mapper.withUpdatedStatus(user, status);

        assertEquals(user.getId(), result.getId());
        assertEquals(user.getEmail(), result.getEmail());
        assertEquals(user.isEmailVerified(), result.isEmailVerified());
        assertEquals(user.getDisplayName(), result.getDisplayName());
        assertEquals(user.getGivenName(), result.getGivenName());
        assertEquals(user.getFamilyName(), result.getFamilyName());
        assertEquals(user.getPictureUri(), result.getPictureUri());
        assertEquals(user.getUserMetadata(), result.getUserMetadata());
        assertEquals(user.getSystemMetadata(), result.getSystemMetadata());
        assertEquals(status, result.getStatus());
    }

    @Test
    void testWhenUserValid_thenReturnOutput() {
        var user = UserTestDataFactory.createActiveUser(TEST_USER_ID);
        var expected = UserTestDataFactory.createActiveOutput(TEST_USER_ID);

        var result = mapper.toOutput(user);

        assertEquals(expected, result);
    }

    private static Stream<User> existingUsers() {
        return Stream.of(UserTestDataFactory.createPendingUser(), UserTestDataFactory.createActiveUser(TEST_USER_ID));
    }

    private static Stream<Arguments> statusChanges() {
        return existingUsers().flatMap(user -> Arrays.stream(UserStatus.values())
                .filter(status -> status != user.getStatus())
                .map(status -> Arguments.of(user, status)));
    }
}
