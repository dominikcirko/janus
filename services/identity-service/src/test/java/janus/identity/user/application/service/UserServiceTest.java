package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.application.port.usecase.model.UserOutput;
import janus.identity.user.domain.type.UserStatus;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class UserServiceTest {

    @Mock
    private UserRepository userRepositoryMock;
    @Mock
    private PasswordCredentialUseCase passwordCredentialUseCaseMock;
    @Mock
    private UserRegistrationUseCase userRegistrationUseCaseMock;
    @Mock
    private UserMapper userMapperMock;
    @Mock
    private User userMock;
    @Mock
    private User mappedUserMock;
    @Mock
    private User savedUserMock;
    @Mock
    private UserOutput outputMock;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepositoryMock, passwordCredentialUseCaseMock,
                userRegistrationUseCaseMock, userMapperMock);
    }

    @Test
    void testWhenUserInputValid_thenDelegateToRegistration() {
        var input = UserTestDataFactory.createValidInput();
        when(userRegistrationUseCaseMock.registerUser(same(input))).thenReturn(outputMock);

        var result = userService.createUser(input);

        assertSame(outputMock, result);
        verify(userRegistrationUseCaseMock).registerUser(same(input));
        verifyNoMoreInteractions(userRegistrationUseCaseMock);
        verifyNoInteractions(userRepositoryMock, passwordCredentialUseCaseMock, userMapperMock);
    }

    @ParameterizedTest
    @MethodSource("registrationFailures")
    void testWhenRegistrationFails_thenPropagateFailureWithoutOtherWrites(RuntimeException failure) {
        var input = UserTestDataFactory.createValidInput();
        when(userRegistrationUseCaseMock.registerUser(same(input))).thenThrow(failure);

        var exception = assertThrows(RuntimeException.class, () -> userService.createUser(input));

        assertSame(failure, exception);
        verify(userRegistrationUseCaseMock).registerUser(same(input));
        verifyNoMoreInteractions(userRegistrationUseCaseMock);
        verifyNoInteractions(userRepositoryMock, userMapperMock, passwordCredentialUseCaseMock);
    }

    @Test
    void testWhenUserExists_thenReturnUser() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));
        when(userMapperMock.toOutput(userMock)).thenReturn(outputMock);

        var result = userService.getUser(TEST_USER_ID);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenUserDoesNotExist_thenRejectRequest() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.getUser(TEST_USER_ID));

        verifyNoInteractions(userMapperMock);
    }

    @Test
    void testWhenUsersExist_thenReturnUsers() {
        when(userRepositoryMock.findAll()).thenReturn(List.of(userMock));
        when(userMapperMock.toOutput(userMock)).thenReturn(outputMock);

        var result = userService.getUsers(null);

        assertEquals(List.of(outputMock), result);
    }

    @Test
    void testWhenNoUsersExist_thenReturnEmptyList() {
        when(userRepositoryMock.findAll()).thenReturn(List.of());

        assertEquals(List.of(), userService.getUsers(null));

        verifyNoInteractions(userMapperMock);
    }

    @Test
    void testWhenUserUpdateValid_thenSaveUpdatedUser() {
        var input = UserTestDataFactory.createValidUpdateInput();
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));
        when(userMapperMock.toUpdatedUser(userMock, input)).thenReturn(mappedUserMock);
        when(userRepositoryMock.save(mappedUserMock)).thenReturn(savedUserMock);
        when(userMapperMock.toOutput(savedUserMock)).thenReturn(outputMock);

        var result = userService.updateUser(TEST_USER_ID, input);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenUserUpdateInputNull_thenRejectUpdate() {
        assertThrows(InvalidRequestException.class, () -> userService.updateUser(TEST_USER_ID, null));

        verifyNoInteractions(userRepositoryMock, userMapperMock);
    }

    @Test
    void testWhenUpdatedUserMissing_thenRejectWithoutMappingOrSaving() {
        var input = UserTestDataFactory.createValidUpdateInput();
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.updateUser(TEST_USER_ID, input));

        verify(userRepositoryMock).findById(TEST_USER_ID);
        verifyNoMoreInteractions(userRepositoryMock);
        verifyNoInteractions(userMapperMock);
    }

    @Test
    void testWhenUpdatedUserMetadataNull_thenRejectUpdate() {
        var input = UserTestDataFactory.createUpdateInputWithMetadata(null);

        assertThrows(InvalidRequestException.class, () -> userService.updateUser(TEST_USER_ID, input));

        verifyNoInteractions(userRepositoryMock, userMapperMock);
    }

    @Test
    void testWhenUserStatusValid_thenSaveChangedStatus() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));
        when(userMapperMock.withUpdatedStatus(userMock, UserStatus.SUSPENDED)).thenReturn(mappedUserMock);
        when(userRepositoryMock.save(mappedUserMock)).thenReturn(savedUserMock);
        when(userMapperMock.toOutput(savedUserMock)).thenReturn(outputMock);

        var result = userService.changeUserStatus(TEST_USER_ID, UserStatus.SUSPENDED);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenUserStatusNull_thenRejectStatusChange() {
        assertThrows(InvalidRequestException.class, () -> userService.changeUserStatus(TEST_USER_ID, null));

        verifyNoInteractions(userRepositoryMock, userMapperMock);
    }

    @Test
    void testWhenStatusChangedForMissingUser_thenRejectWithoutMappingOrSaving() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> userService.changeUserStatus(TEST_USER_ID, UserStatus.SUSPENDED));

        verify(userRepositoryMock).findById(TEST_USER_ID);
        verifyNoMoreInteractions(userRepositoryMock);
        verifyNoInteractions(userMapperMock);
    }

    @Test
    void testWhenUserExists_thenDeleteUserAndPasswordCredential() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));

        userService.deleteUser(TEST_USER_ID);

        var order = inOrder(userRepositoryMock, passwordCredentialUseCaseMock);
        order.verify(userRepositoryMock).findById(TEST_USER_ID);
        order.verify(passwordCredentialUseCaseMock).deletePasswordCredential(TEST_USER_ID);
        order.verify(userRepositoryMock).deleteById(TEST_USER_ID);
    }

    @Test
    void testWhenDeletedUserMissing_thenDoNotDeleteUserOrCredential() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.deleteUser(TEST_USER_ID));

        verify(userRepositoryMock).findById(TEST_USER_ID);
        verifyNoMoreInteractions(userRepositoryMock);
        verifyNoInteractions(passwordCredentialUseCaseMock);
    }

    @Test
    void testWhenCredentialDeletionFails_thenDoNotDeleteUser() {
        var failure = new DataAccessResourceFailureException("Credential deletion failed");
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userMock));
        doThrow(failure).when(passwordCredentialUseCaseMock).deletePasswordCredential(TEST_USER_ID);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> userService.deleteUser(TEST_USER_ID));

        assertSame(failure, exception);
        verify(userRepositoryMock, never()).deleteById(TEST_USER_ID);
    }

    private static Stream<RuntimeException> registrationFailures() {
        return Stream.of(new InvalidRequestException("User input must not be null"),
                new ResourceAlreadyExistsException("User", "email", TEST_EMAIL));
    }
}
