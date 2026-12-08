package janus.identity.user.application.service;

import janus.common.security.authorization.JanusApiScope;
import janus.common.security.authorization.exception.InsufficientScopeException;
import janus.common.tenancy.TenantRole;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.UserUseCase;
import janus.identity.user.application.service.testhelper.UserServiceSecurityTestConfig;
import janus.identity.user.domain.type.UserStatus;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.USERS_READ;
import static janus.common.security.authorization.JanusApiScope.USERS_WRITE;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(UserServiceSecurityTestConfig.class)
public class UserServiceSecurityIntegrationTest {

    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String CREATE_USER = "create user";
    private static final String READ_USER = "read user";
    private static final String LIST_USERS = "list users";
    private static final String UPDATE_USER = "update user";
    private static final String CHANGE_STATUS = "change status";
    private static final String DELETE_USER = "delete user";

    @Autowired
    private UserUseCase userService;

    @MockitoBean
    private UserRepository userRepositoryMock;
    @MockitoBean
    private PasswordCredentialUseCase passwordCredentialUseCaseMock;
    @MockitoBean
    private UserRegistrationUseCase userRegistrationUseCaseMock;
    @MockitoBean
    private UserMapper userMapperMock;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @MethodSource("ordinaryRoles")
    void testWhenCallerHasReadScope_thenAllowOwnProfile(TenantRole role) {
        authenticate(role, USERS_READ);
        var user = UserTestDataFactory.createActiveUser();
        var output = UserTestDataFactory.createActiveOutput();
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(user));
        when(userMapperMock.toOutput(user)).thenReturn(output);

        assertSame(output, userService.getUser(TEST_USER_ID));

        verify(userRepositoryMock).findById(TEST_USER_ID);
    }

    @ParameterizedTest
    @MethodSource("ordinaryRoles")
    void testWhenCallerHasWriteScope_thenAllowOwnProfileUpdate(TenantRole role) {
        authenticate(role, USERS_WRITE);
        var user = UserTestDataFactory.createActiveUser();
        var input = UserTestDataFactory.createValidUpdateInput();
        var output = UserTestDataFactory.createActiveOutput();
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(user));
        when(userMapperMock.toUpdatedUser(user, input)).thenReturn(user);
        when(userRepositoryMock.save(user)).thenReturn(user);
        when(userMapperMock.toOutput(user)).thenReturn(output);

        assertSame(output, userService.updateUser(TEST_USER_ID, input));

        verify(userRepositoryMock).save(user);
    }

    @Test
    void testWhenMemberHasReadScope_thenDenyOtherProfile() {
        authenticate(TenantRole.MEMBER, USERS_READ);

        var exception = assertThrows(AccessDeniedException.class, () -> userService.getUser(OTHER_USER_ID));

        assertFalse(exception instanceof InsufficientScopeException);
        assertNoDependenciesCalled();
    }

    @Test
    void testWhenMemberHasWriteScope_thenDenyOtherProfileUpdate() {
        authenticate(TenantRole.MEMBER, USERS_WRITE);
        var input = UserTestDataFactory.createValidUpdateInput();

        var exception = assertThrows(AccessDeniedException.class,
                () -> userService.updateUser(OTHER_USER_ID, input));

        assertFalse(exception instanceof InsufficientScopeException);
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasReadScope_thenAllowOtherProfile(TenantRole role) {
        authenticate(role, USERS_READ);
        var user = UserTestDataFactory.createActiveUser(OTHER_USER_ID);
        var output = UserTestDataFactory.createActiveOutput(OTHER_USER_ID);
        when(userRepositoryMock.findById(OTHER_USER_ID)).thenReturn(Optional.of(user));
        when(userMapperMock.toOutput(user)).thenReturn(output);

        assertSame(output, userService.getUser(OTHER_USER_ID));

        verify(userRepositoryMock).findById(OTHER_USER_ID);
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasWriteScope_thenAllowOtherProfileUpdate(TenantRole role) {
        authenticate(role, USERS_WRITE);
        var user = UserTestDataFactory.createActiveUser(OTHER_USER_ID);
        var input = UserTestDataFactory.createValidUpdateInput();
        var output = UserTestDataFactory.createActiveOutput(OTHER_USER_ID);
        when(userRepositoryMock.findById(OTHER_USER_ID)).thenReturn(Optional.of(user));
        when(userMapperMock.toUpdatedUser(user, input)).thenReturn(user);
        when(userRepositoryMock.save(user)).thenReturn(user);
        when(userMapperMock.toOutput(user)).thenReturn(output);

        assertSame(output, userService.updateUser(OTHER_USER_ID, input));

        verify(userRepositoryMock).save(user);
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasReadScope_thenAllowListingUsers(TenantRole role) {
        authenticate(role, USERS_READ);
        var user = UserTestDataFactory.createActiveUser(OTHER_USER_ID);
        var output = UserTestDataFactory.createActiveOutput(OTHER_USER_ID);
        when(userRepositoryMock.findAll()).thenReturn(List.of(user));
        when(userMapperMock.toOutput(user)).thenReturn(output);

        assertEquals(List.of(output), userService.getUsers());

        verify(userRepositoryMock).findAll();
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasWriteScope_thenAllowUserCreation(TenantRole role) {
        authenticate(role, USERS_WRITE);
        var input = UserTestDataFactory.createValidInput();
        var output = UserTestDataFactory.createActiveOutput(OTHER_USER_ID);
        when(userRegistrationUseCaseMock.registerUser(input)).thenReturn(output);

        assertSame(output, userService.createUser(input));

        verify(userRegistrationUseCaseMock).registerUser(input);
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasWriteScope_thenAllowOtherUserStatusChange(TenantRole role) {
        authenticate(role, USERS_WRITE);
        var user = UserTestDataFactory.createActiveUser(OTHER_USER_ID);
        var output = UserTestDataFactory.createActiveOutput(OTHER_USER_ID);
        when(userRepositoryMock.findById(OTHER_USER_ID)).thenReturn(Optional.of(user));
        when(userMapperMock.withUpdatedStatus(user, UserStatus.SUSPENDED)).thenReturn(user);
        when(userRepositoryMock.save(user)).thenReturn(user);
        when(userMapperMock.toOutput(user)).thenReturn(output);

        assertSame(output, userService.changeUserStatus(OTHER_USER_ID, UserStatus.SUSPENDED));

        verify(userRepositoryMock).save(user);
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasWriteScope_thenAllowOtherUserDeletion(TenantRole role) {
        authenticate(role, USERS_WRITE);
        when(userRepositoryMock.findById(OTHER_USER_ID))
                .thenReturn(Optional.of(UserTestDataFactory.createActiveUser(OTHER_USER_ID)));

        userService.deleteUser(OTHER_USER_ID);

        verify(passwordCredentialUseCaseMock).deletePasswordCredential(OTHER_USER_ID);
        verify(userRepositoryMock).deleteById(OTHER_USER_ID);
    }

    @ParameterizedTest
    @MethodSource("administratorOperations")
    void testWhenMemberHasRequiredScope_thenDenyAdministratorOperation(
            String operationName, JanusApiScope scope, Consumer<UserUseCase> operation) {
        authenticate(TenantRole.MEMBER, scope);

        var exception = assertThrows(AccessDeniedException.class, () -> operation.accept(userService), operationName);

        assertFalse(exception instanceof InsufficientScopeException);
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenOwnerLacksRequiredScope_thenDenyBeforeCallingDependencies(
            String operationName, JanusApiScope scope, Consumer<UserUseCase> operation) {
        authenticate(TenantRole.OWNER);

        var exception = assertThrows(InsufficientScopeException.class,
                () -> operation.accept(userService), operationName);

        assertEquals(scope, exception.getRequiredScope());
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenAuthenticationMissing_thenDenyBeforeCallingDependencies(
            String operationName, JanusApiScope scope, Consumer<UserUseCase> operation) {
        var exception = assertThrows(RuntimeException.class,
                () -> operation.accept(userService), operationName);

        assertInstanceOf(AuthenticationCredentialsNotFoundException.class,
                NestedExceptionUtils.getMostSpecificCause(exception));
        assertNoDependenciesCalled();
    }

    @Test
    void testWhenAuthenticationNotAuthenticated_thenDenyDespiteScopeAndOwnership() {
        authenticate(TenantRole.MEMBER, USERS_READ);
        SecurityContextHolder.getContext().getAuthentication().setAuthenticated(false);

        var exception = assertThrows(AccessDeniedException.class, () -> userService.getUser(TEST_USER_ID));

        assertFalse(exception instanceof InsufficientScopeException);
        assertNoDependenciesCalled();
    }

    private void authenticate(TenantRole role, JanusApiScope... scopes) {
        var authorities = new ArrayList<SimpleGrantedAuthority>();
        if (role != null) {
            authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + role.name()));
        }
        for (var scope : scopes) {
            authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + scope.value()));
        }
        var authentication = new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null, authorities);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }

    private void assertNoDependenciesCalled() {
        verifyNoInteractions(userRepositoryMock, passwordCredentialUseCaseMock,
                userRegistrationUseCaseMock, userMapperMock);
    }

    private static Stream<TenantRole> ordinaryRoles() {
        return Stream.of(null, TenantRole.MEMBER);
    }

    private static Stream<TenantRole> administratorRoles() {
        return Stream.of(TenantRole.ADMIN, TenantRole.OWNER);
    }

    private static Stream<Arguments> administratorOperations() {
        return Stream.of(
                operation(CREATE_USER, USERS_WRITE, service -> service.createUser(UserTestDataFactory.createValidInput())),
                operation(LIST_USERS, USERS_READ, UserUseCase::getUsers),
                operation(CHANGE_STATUS, USERS_WRITE,
                        service -> service.changeUserStatus(TEST_USER_ID, UserStatus.SUSPENDED)),
                operation(DELETE_USER, USERS_WRITE, service -> service.deleteUser(TEST_USER_ID)));
    }

    private static Stream<Arguments> protectedOperations() {
        return Stream.of(
                operation(CREATE_USER, USERS_WRITE, service -> service.createUser(UserTestDataFactory.createValidInput())),
                operation(READ_USER, USERS_READ, service -> service.getUser(TEST_USER_ID)),
                operation(LIST_USERS, USERS_READ, UserUseCase::getUsers),
                operation(UPDATE_USER, USERS_WRITE,
                        service -> service.updateUser(TEST_USER_ID, UserTestDataFactory.createValidUpdateInput())),
                operation(CHANGE_STATUS, USERS_WRITE,
                        service -> service.changeUserStatus(TEST_USER_ID, UserStatus.SUSPENDED)),
                operation(DELETE_USER, USERS_WRITE, service -> service.deleteUser(TEST_USER_ID)));
    }

    private static Arguments operation(String name, JanusApiScope scope, Consumer<UserUseCase> action) {
        return Arguments.of(name, scope, action);
    }
}
