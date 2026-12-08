package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.PasswordCredentialRepository;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.model.PasswordCredential;
import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.application.port.usecase.model.UserCreateInput;
import janus.identity.user.application.port.usecase.model.UserOutput;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.stream.Stream;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD_HASH;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class UserRegistrationServiceTest {

    private static final String UNNORMALIZED_EMAIL = " User@Example.COM ";
    private static final Instant TEST_NOW = Instant.parse("2026-12-08T00:00:00Z");

    @Mock
    private UserRepository userRepositoryMock;
    @Mock
    private PasswordCredentialRepository passwordCredentialRepositoryMock;
    @Mock
    private PasswordEncoder passwordEncoderMock;
    @Mock
    private UserMapper userMapperMock;
    @Mock
    private User mappedUserMock;
    @Mock
    private User savedUserMock;
    @Mock
    private UserOutput outputMock;

    private UserRegistrationService registrationService;

    @BeforeEach
    void setUp() {
        registrationService = new UserRegistrationService(userRepositoryMock,
                passwordCredentialRepositoryMock, passwordEncoderMock, userMapperMock);
    }

    @Test
    void testWhenUserInputValid_thenNormalizeEmailAndSaveHashedCredential() {
        var input = UserTestDataFactory.createInputWithEmail(UNNORMALIZED_EMAIL);
        when(userRepositoryMock.existsByEmail(TEST_EMAIL)).thenReturn(false);
        when(userMapperMock.toUser(input, TEST_EMAIL)).thenReturn(mappedUserMock);
        when(userRepositoryMock.save(mappedUserMock)).thenReturn(savedUserMock);
        when(savedUserMock.getId()).thenReturn(TEST_USER_ID);
        when(passwordEncoderMock.encode(TEST_PASSWORD)).thenReturn(TEST_PASSWORD_HASH);
        when(userMapperMock.toOutput(savedUserMock)).thenReturn(outputMock);

        try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(TEST_NOW);

            assertSame(outputMock, registrationService.registerUser(input));
        }

        var credentialCaptor = ArgumentCaptor.forClass(PasswordCredential.class);
        var order = inOrder(userRepositoryMock, passwordCredentialRepositoryMock);
        order.verify(userRepositoryMock).existsByEmail(TEST_EMAIL);
        order.verify(userRepositoryMock).save(mappedUserMock);
        order.verify(passwordCredentialRepositoryMock).create(credentialCaptor.capture());
        var credential = credentialCaptor.getValue();
        assertEquals(TEST_USER_ID, credential.getUserId());
        assertEquals(TEST_PASSWORD_HASH, credential.getPasswordHash());
        assertEquals(TEST_NOW, credential.getPasswordChangedAt());
        assertFalse(credential.isMustChangePassword());
    }

    @Test
    void testWhenUserInputNull_thenRejectRegistration() {
        assertRegistrationRejected(null, "User input must not be null");
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenEmailMissingOrBlank_thenRejectRegistration(String email) {
        assertRegistrationRejected(UserTestDataFactory.createInputWithEmail(email),
                "User email must not be null or blank");
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenPasswordMissingOrBlank_thenRejectRegistration(String password) {
        assertRegistrationRejected(UserTestDataFactory.createInputWithPassword(password),
                "User password must not be null or blank");
    }

    @Test
    void testWhenMetadataMissing_thenRejectRegistration() {
        assertRegistrationRejected(UserTestDataFactory.createInputWithMetadata(null),
                "User metadata must not be null");
    }

    @Test
    void testWhenNormalizedEmailAlreadyExists_thenRejectWithoutCreatingUserOrCredential() {
        var input = UserTestDataFactory.createInputWithEmail(UNNORMALIZED_EMAIL);
        when(userRepositoryMock.existsByEmail(TEST_EMAIL)).thenReturn(true);

        assertThrows(ResourceAlreadyExistsException.class, () -> registrationService.registerUser(input));

        verify(userRepositoryMock, never()).save(any(User.class));
        verifyNoInteractions(passwordCredentialRepositoryMock, passwordEncoderMock, userMapperMock);
    }

    @Test
    void testWhenUserSaveFails_thenDoNotCreateCredential() {
        var input = UserTestDataFactory.createValidInput();
        var failure = new DataAccessResourceFailureException("User save failed");
        when(userRepositoryMock.existsByEmail(TEST_EMAIL)).thenReturn(false);
        when(userMapperMock.toUser(input, TEST_EMAIL)).thenReturn(mappedUserMock);
        when(userRepositoryMock.save(mappedUserMock)).thenThrow(failure);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> registrationService.registerUser(input));

        assertSame(failure, exception);
        verifyNoInteractions(passwordCredentialRepositoryMock);
        verify(userMapperMock, never()).toOutput(any(User.class));
    }

    @Test
    void testWhenPasswordEncodingFails_thenDoNotCreateCredential() {
        var input = UserTestDataFactory.createValidInput();
        var failure = new IllegalStateException("Password encoding failed");
        when(userRepositoryMock.existsByEmail(TEST_EMAIL)).thenReturn(false);
        when(userMapperMock.toUser(input, TEST_EMAIL)).thenReturn(mappedUserMock);
        when(userRepositoryMock.save(mappedUserMock)).thenReturn(savedUserMock);
        when(savedUserMock.getId()).thenReturn(TEST_USER_ID);
        when(passwordEncoderMock.encode(TEST_PASSWORD)).thenThrow(failure);

        var exception = assertThrows(IllegalStateException.class, () -> registrationService.registerUser(input));

        assertSame(failure, exception);
        verifyNoInteractions(passwordCredentialRepositoryMock);
        verify(userMapperMock, never()).toOutput(any(User.class));
    }

    @Test
    void testWhenCredentialCreationFails_thenDoNotReturnUserOutput() {
        var input = UserTestDataFactory.createValidInput();
        var failure = new DataAccessResourceFailureException("Credential creation failed");
        when(userRepositoryMock.existsByEmail(TEST_EMAIL)).thenReturn(false);
        when(userMapperMock.toUser(input, TEST_EMAIL)).thenReturn(mappedUserMock);
        when(userRepositoryMock.save(mappedUserMock)).thenReturn(savedUserMock);
        when(savedUserMock.getId()).thenReturn(TEST_USER_ID);
        when(passwordEncoderMock.encode(TEST_PASSWORD)).thenReturn(TEST_PASSWORD_HASH);
        doThrow(failure).when(passwordCredentialRepositoryMock).create(any(PasswordCredential.class));

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> registrationService.registerUser(input));

        assertSame(failure, exception);
        verify(userMapperMock, never()).toOutput(any(User.class));
    }

    private void assertRegistrationRejected(UserCreateInput input, String expectedMessage) {
        var exception = assertThrows(InvalidRequestException.class, () -> registrationService.registerUser(input));

        assertEquals(expectedMessage, exception.getMessage());
        verifyNoInteractions(userRepositoryMock, passwordCredentialRepositoryMock, passwordEncoderMock, userMapperMock);
    }

    private static Stream<String> blankValues() {
        return Stream.of(null, "", " ", "\t", "\n", "\u2003");
    }
}
