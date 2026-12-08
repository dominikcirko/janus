package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.identity.user.application.port.out.PasswordCredentialRepository;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.model.PasswordCredential;
import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.domain.type.UserStatus;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_NEW_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_NEW_PASSWORD_HASH;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD_HASH;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class PasswordCredentialServiceTest {

    private static final String BLANK_VALUE = " ";
    private static final String UNNORMALIZED_EMAIL = " User@Example.COM ";
    private static final Instant TEST_NOW = Instant.parse("2026-12-08T00:00:00Z");

    @Mock
    private PasswordCredentialRepository passwordCredentialRepositoryMock;
    @Mock
    private UserRepository userRepositoryMock;
    @Mock
    private PasswordEncoder passwordEncoderMock;
    @Mock
    private User userMock;

    private PasswordCredentialService passwordCredentialService;

    @BeforeEach
    void setUp() {
        passwordCredentialService = new PasswordCredentialService(
                passwordCredentialRepositoryMock,
                userRepositoryMock,
                passwordEncoderMock
        );
    }

    @Test
    void testWhenPasswordCredentialValid_thenHashAndSaveCredential() {
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordCredentialRepositoryMock.existsByUserId(TEST_USER_ID)).thenReturn(false);
        when(passwordEncoderMock.encode(TEST_PASSWORD)).thenReturn(TEST_PASSWORD_HASH);

        passwordCredentialService.createPasswordCredential(TEST_USER_ID, TEST_PASSWORD, true);

        var credentialCaptor = ArgumentCaptor.forClass(PasswordCredential.class);
        verify(passwordCredentialRepositoryMock).create(credentialCaptor.capture());
        var savedCredential = credentialCaptor.getValue();

        assertEquals(TEST_USER_ID, savedCredential.getUserId());
        assertEquals(TEST_PASSWORD_HASH, savedCredential.getPasswordHash());
        assertNotNull(savedCredential.getPasswordChangedAt());
        assertTrue(savedCredential.isMustChangePassword());
    }

    @Test
    void testWhenUserIdNull_thenRejectCredentialCreation() {
        assertThrows(
                InvalidRequestException.class,
                () -> passwordCredentialService.createPasswordCredential(null, TEST_PASSWORD, false)
        );

        verifyNoInteractions(userRepositoryMock, passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenPasswordBlank_thenRejectCredentialCreation() {
        assertThrows(
                InvalidRequestException.class,
                () -> passwordCredentialService.createPasswordCredential(TEST_USER_ID, BLANK_VALUE, false)
        );

        verifyNoInteractions(userRepositoryMock, passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenUserDoesNotExist_thenRejectCredentialCreation() {
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(false);

        assertThrows(
                ResourceNotFoundException.class,
                () -> passwordCredentialService.createPasswordCredential(TEST_USER_ID, TEST_PASSWORD, false)
        );

        verifyNoInteractions(passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenPasswordCredentialAlreadyExists_thenRejectCreation() {
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordCredentialRepositoryMock.existsByUserId(TEST_USER_ID)).thenReturn(true);

        assertThrows(
                ResourceAlreadyExistsException.class,
                () -> passwordCredentialService.createPasswordCredential(TEST_USER_ID, TEST_PASSWORD, false)
        );

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenPasswordMatches_thenReturnTrue() {
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(true);

        var result = passwordCredentialService.verifyPassword(TEST_USER_ID, TEST_PASSWORD);

        assertTrue(result);
    }

    @Test
    void testWhenUserDoesNotExist_thenPasswordDoesNotMatch() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        var result = passwordCredentialService.verifyPassword(TEST_USER_ID, TEST_PASSWORD);

        assertFalse(result);
        verifyNoInteractions(passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenCredentialDoesNotExist_thenPasswordDoesNotMatch() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.empty());

        var result = passwordCredentialService.verifyPassword(TEST_USER_ID, TEST_PASSWORD);

        assertFalse(result);
        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenPasswordDoesNotMatchHash_thenReturnFalse() {
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(false);

        var result = passwordCredentialService.verifyPassword(TEST_USER_ID, TEST_PASSWORD);

        assertFalse(result);
    }

    @ParameterizedTest
    @ValueSource(strings = {TEST_PASSWORD, BLANK_VALUE + TEST_PASSWORD + BLANK_VALUE})
    void testWhenActiveUserPasswordMatches_thenAuthenticateWithNormalizedEmailAndUnchangedPassword(String password) {
        var user = UserTestDataFactory.createActiveUser();
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.findByEmail(TEST_EMAIL)).thenReturn(Optional.of(user));
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(password, TEST_PASSWORD_HASH)).thenReturn(true);

        var result = passwordCredentialService.authenticate(UNNORMALIZED_EMAIL, password);

        assertEquals(Optional.of(TEST_USER_ID), result);
        verify(passwordEncoderMock).matches(password, TEST_PASSWORD_HASH);
    }

    @Test
    void testWhenAuthenticationUserMissing_thenReturnEmptyWithoutCheckingPassword() {
        when(userRepositoryMock.findByEmail(TEST_EMAIL)).thenReturn(Optional.empty());

        var result = passwordCredentialService.authenticate(UNNORMALIZED_EMAIL, TEST_PASSWORD);

        assertEquals(Optional.empty(), result);
        verifyNoInteractions(passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
    void testWhenAuthenticationUserInactive_thenReturnEmptyWithoutCheckingPassword(UserStatus status) {
        var user = User.builder().id(TEST_USER_ID).email(TEST_EMAIL).status(status).build();
        when(userRepositoryMock.findByEmail(TEST_EMAIL)).thenReturn(Optional.of(user));

        var result = passwordCredentialService.authenticate(TEST_EMAIL, TEST_PASSWORD);

        assertEquals(Optional.empty(), result);
        verifyNoInteractions(passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenAuthenticationCredentialMissing_thenReturnEmptyWithoutCheckingPassword() {
        when(userRepositoryMock.findByEmail(TEST_EMAIL))
                .thenReturn(Optional.of(UserTestDataFactory.createActiveUser()));
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.empty());

        var result = passwordCredentialService.authenticate(TEST_EMAIL, TEST_PASSWORD);

        assertEquals(Optional.empty(), result);
        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenAuthenticationPasswordDoesNotMatch_thenReturnEmpty() {
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.findByEmail(TEST_EMAIL))
                .thenReturn(Optional.of(UserTestDataFactory.createActiveUser()));
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(false);

        assertEquals(Optional.empty(), passwordCredentialService.authenticate(TEST_EMAIL, TEST_PASSWORD));
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenAuthenticationEmailMissingOrBlank_thenRejectBeforeRepositoryAccess(String email) {
        var exception = assertThrows(InvalidRequestException.class,
                () -> passwordCredentialService.authenticate(email, TEST_PASSWORD));

        assertEquals("User email must not be null or blank", exception.getMessage());
        verifyNoInteractions(userRepositoryMock, passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenAuthenticationPasswordMissingOrBlank_thenRejectBeforeRepositoryAccess(String password) {
        var exception = assertThrows(InvalidRequestException.class,
                () -> passwordCredentialService.authenticate(TEST_EMAIL, password));

        assertEquals("Password must not be null or blank", exception.getMessage());
        verifyNoInteractions(userRepositoryMock, passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenAuthenticationCredentialLookupFails_thenPropagateFailureInsteadOfInvalidCredentials() {
        var failure = new DataAccessResourceFailureException("Credential lookup failed");
        when(userRepositoryMock.findByEmail(TEST_EMAIL))
                .thenReturn(Optional.of(UserTestDataFactory.createActiveUser()));
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenThrow(failure);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> passwordCredentialService.authenticate(TEST_EMAIL, TEST_PASSWORD));

        assertSame(failure, exception);
        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenPasswordChangeValid_thenHashAndSaveNewPassword() {
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(true);
        when(passwordEncoderMock.encode(TEST_NEW_PASSWORD)).thenReturn(TEST_NEW_PASSWORD_HASH);

        passwordCredentialService.changePassword(TEST_USER_ID, TEST_PASSWORD, TEST_NEW_PASSWORD);

        var credentialCaptor = ArgumentCaptor.forClass(PasswordCredential.class);
        verify(passwordCredentialRepositoryMock).update(credentialCaptor.capture());
        var savedCredential = credentialCaptor.getValue();

        assertEquals(TEST_USER_ID, savedCredential.getUserId());
        assertEquals(TEST_NEW_PASSWORD_HASH, savedCredential.getPasswordHash());
        assertNotNull(savedCredential.getPasswordChangedAt());
        assertFalse(savedCredential.isMustChangePassword());
    }

    @Test
    void testWhenCurrentPasswordInvalid_thenRejectPasswordChange() {
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(false);

        assertThrows(
                ForbiddenException.class,
                () -> passwordCredentialService.changePassword(TEST_USER_ID, TEST_PASSWORD, TEST_NEW_PASSWORD)
        );

        verify(passwordEncoderMock, never()).encode(TEST_NEW_PASSWORD);
        verify(passwordCredentialRepositoryMock, never()).update(any());
    }

    @Test
    void testWhenPasswordCredentialDoesNotExist_thenRejectPasswordChange() {
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordCredentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> passwordCredentialService.changePassword(TEST_USER_ID, TEST_PASSWORD, TEST_NEW_PASSWORD)
        );

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenPasswordResetValid_thenUpdateHashAndTimestampWithoutCheckingCurrentPassword() {
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordEncoderMock.encode(TEST_NEW_PASSWORD)).thenReturn(TEST_NEW_PASSWORD_HASH);

        try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(TEST_NOW);

            passwordCredentialService.resetPassword(TEST_USER_ID, TEST_NEW_PASSWORD);
        }

        var credentialCaptor = ArgumentCaptor.forClass(PasswordCredential.class);
        verify(passwordCredentialRepositoryMock).update(credentialCaptor.capture());
        var credential = credentialCaptor.getValue();
        assertEquals(TEST_USER_ID, credential.getUserId());
        assertEquals(TEST_NEW_PASSWORD_HASH, credential.getPasswordHash());
        assertEquals(TEST_NOW, credential.getPasswordChangedAt());
        assertFalse(credential.isMustChangePassword());
        verify(passwordEncoderMock, never()).matches(any(), any());
    }

    @Test
    void testWhenResetUserIdNull_thenRejectBeforeRepositoryAccess() {
        var exception = assertThrows(InvalidRequestException.class,
                () -> passwordCredentialService.resetPassword(null, TEST_NEW_PASSWORD));

        assertEquals("User id must not be null", exception.getMessage());
        verifyNoInteractions(userRepositoryMock, passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenResetPasswordMissingOrBlank_thenRejectBeforeRepositoryAccess(String password) {
        var exception = assertThrows(InvalidRequestException.class,
                () -> passwordCredentialService.resetPassword(TEST_USER_ID, password));

        assertEquals("New password must not be null or blank", exception.getMessage());
        verifyNoInteractions(userRepositoryMock, passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenResetUserMissing_thenRejectWithoutHashingOrWritingCredential() {
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class,
                () -> passwordCredentialService.resetPassword(TEST_USER_ID, TEST_NEW_PASSWORD));

        verifyNoInteractions(passwordCredentialRepositoryMock, passwordEncoderMock);
    }

    @Test
    void testWhenResetPasswordEncodingFails_thenDoNotWriteCredential() {
        var failure = new IllegalStateException("Password encoding failed");
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordEncoderMock.encode(TEST_NEW_PASSWORD)).thenThrow(failure);

        var exception = assertThrows(IllegalStateException.class,
                () -> passwordCredentialService.resetPassword(TEST_USER_ID, TEST_NEW_PASSWORD));

        assertSame(failure, exception);
        verifyNoInteractions(passwordCredentialRepositoryMock);
    }

    @Test
    void testWhenResetCredentialUpdateFails_thenPropagateFailure() {
        var failure = new DataAccessResourceFailureException("Credential update failed");
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(passwordEncoderMock.encode(TEST_NEW_PASSWORD)).thenReturn(TEST_NEW_PASSWORD_HASH);
        doThrow(failure).when(passwordCredentialRepositoryMock).update(any(PasswordCredential.class));

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> passwordCredentialService.resetPassword(TEST_USER_ID, TEST_NEW_PASSWORD));

        assertSame(failure, exception);
    }

    @Test
    void testWhenUserExists_thenDeletePasswordCredential() {
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);

        passwordCredentialService.deletePasswordCredential(TEST_USER_ID);

        verify(passwordCredentialRepositoryMock).deleteByUserId(TEST_USER_ID);
    }

    private static Stream<String> blankValues() {
        return Stream.of(null, "", BLANK_VALUE, "\t", "\n", "\u2003");
    }
}
