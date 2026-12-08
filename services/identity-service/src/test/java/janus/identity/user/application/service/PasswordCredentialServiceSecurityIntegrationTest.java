package janus.identity.user.application.service;

import janus.common.security.authorization.JanusApiScope;
import janus.common.security.authorization.exception.InsufficientScopeException;
import janus.common.tenancy.TenantRole;
import janus.identity.user.application.port.out.PasswordCredentialRepository;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.model.PasswordCredential;
import janus.identity.user.application.service.testhelper.PasswordCredentialServiceSecurityTestConfig;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.PASSWORDS_CHANGE;
import static janus.common.security.authorization.JanusApiScope.PASSWORDS_RESET;
import static janus.common.security.authorization.JanusApiScope.PASSWORDS_VERIFY;
import static janus.common.security.authorization.JanusApiScope.USERS_WRITE;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_NEW_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_NEW_PASSWORD_HASH;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD_HASH;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(PasswordCredentialServiceSecurityTestConfig.class)
public class PasswordCredentialServiceSecurityIntegrationTest {

    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String CREATE_CREDENTIAL = "create credential";
    private static final String VERIFY_PASSWORD = "verify password";
    private static final String CHANGE_PASSWORD = "change password";
    private static final String RESET_PASSWORD = "reset password";
    private static final String DELETE_CREDENTIAL = "delete credential";

    @Autowired
    private PasswordCredentialUseCase passwordService;

    @MockitoBean
    private UserRepository userRepositoryMock;
    @MockitoBean
    private PasswordCredentialRepository credentialRepositoryMock;
    @MockitoBean
    private PasswordEncoder passwordEncoderMock;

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
    void testWhenCallerHasVerifyScope_thenAllowOwnPasswordVerification(TenantRole role) {
        authenticate(role, PASSWORDS_VERIFY);
        var user = UserTestDataFactory.createActiveUser();
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(user));
        when(credentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(true);

        assertTrue(passwordService.verifyPassword(TEST_USER_ID, TEST_PASSWORD));

        verify(passwordEncoderMock).matches(TEST_PASSWORD, TEST_PASSWORD_HASH);
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasVerifyScope_thenAllowOtherPasswordVerification(TenantRole role) {
        authenticate(role, PASSWORDS_VERIFY);
        var user = UserTestDataFactory.createActiveUser(OTHER_USER_ID);
        var credential = UserTestDataFactory.createPasswordCredential(OTHER_USER_ID);
        when(userRepositoryMock.findById(OTHER_USER_ID)).thenReturn(Optional.of(user));
        when(credentialRepositoryMock.findByUserId(OTHER_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(true);

        assertTrue(passwordService.verifyPassword(OTHER_USER_ID, TEST_PASSWORD));

        verify(credentialRepositoryMock).findByUserId(OTHER_USER_ID);
    }

    @Test
    void testWhenMemberHasVerifyScope_thenDenyOtherPasswordVerification() {
        authenticate(TenantRole.MEMBER, PASSWORDS_VERIFY);

        var exception = assertThrows(AccessDeniedException.class,
                () -> passwordService.verifyPassword(OTHER_USER_ID, TEST_PASSWORD));

        assertFalse(exception instanceof InsufficientScopeException);
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("callerRoles")
    void testWhenCallerHasChangeScope_thenAllowOwnPasswordChangeWithCurrentPassword(TenantRole role) {
        authenticate(role, PASSWORDS_CHANGE);
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.existsById(TEST_USER_ID)).thenReturn(true);
        when(credentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(true);
        when(passwordEncoderMock.encode(TEST_NEW_PASSWORD)).thenReturn(TEST_NEW_PASSWORD_HASH);

        passwordService.changePassword(TEST_USER_ID, TEST_PASSWORD, TEST_NEW_PASSWORD);

        var credentialCaptor = ArgumentCaptor.forClass(PasswordCredential.class);
        verify(credentialRepositoryMock).update(credentialCaptor.capture());
        assertEquals(TEST_USER_ID, credentialCaptor.getValue().getUserId());
        assertEquals(TEST_NEW_PASSWORD_HASH, credentialCaptor.getValue().getPasswordHash());
        verify(passwordEncoderMock).matches(TEST_PASSWORD, TEST_PASSWORD_HASH);
    }

    @ParameterizedTest
    @MethodSource("callerRoles")
    void testWhenCallerHasChangeScope_thenDenyOtherPasswordChangeEvenForAdministrators(TenantRole role) {
        authenticate(role, PASSWORDS_CHANGE);

        var exception = assertThrows(AccessDeniedException.class,
                () -> passwordService.changePassword(OTHER_USER_ID, TEST_PASSWORD, TEST_NEW_PASSWORD));

        assertFalse(exception instanceof InsufficientScopeException);
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorHasResetScope_thenResetOtherPasswordWithoutCurrentPassword(TenantRole role) {
        authenticate(role, PASSWORDS_RESET);
        when(userRepositoryMock.existsById(OTHER_USER_ID)).thenReturn(true);
        when(passwordEncoderMock.encode(TEST_NEW_PASSWORD)).thenReturn(TEST_NEW_PASSWORD_HASH);

        passwordService.resetPassword(OTHER_USER_ID, TEST_NEW_PASSWORD);

        var credentialCaptor = ArgumentCaptor.forClass(PasswordCredential.class);
        verify(credentialRepositoryMock).update(credentialCaptor.capture());
        assertEquals(OTHER_USER_ID, credentialCaptor.getValue().getUserId());
        assertEquals(TEST_NEW_PASSWORD_HASH, credentialCaptor.getValue().getPasswordHash());
        verify(passwordEncoderMock, never()).matches(any(), any());
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorCreatesCredential_thenAllowInternalRoleGuardedOperation(TenantRole role) {
        authenticate(role);
        when(userRepositoryMock.existsById(OTHER_USER_ID)).thenReturn(true);
        when(credentialRepositoryMock.existsByUserId(OTHER_USER_ID)).thenReturn(false);
        when(passwordEncoderMock.encode(TEST_PASSWORD)).thenReturn(TEST_PASSWORD_HASH);

        passwordService.createPasswordCredential(OTHER_USER_ID, TEST_PASSWORD, true);

        var credentialCaptor = ArgumentCaptor.forClass(PasswordCredential.class);
        verify(credentialRepositoryMock).create(credentialCaptor.capture());
        assertEquals(OTHER_USER_ID, credentialCaptor.getValue().getUserId());
        assertEquals(TEST_PASSWORD_HASH, credentialCaptor.getValue().getPasswordHash());
        assertTrue(credentialCaptor.getValue().isMustChangePassword());
    }

    @ParameterizedTest
    @MethodSource("administratorRoles")
    void testWhenAdministratorDeletesCredential_thenAllowInternalRoleGuardedOperation(TenantRole role) {
        authenticate(role);
        when(userRepositoryMock.existsById(OTHER_USER_ID)).thenReturn(true);

        passwordService.deletePasswordCredential(OTHER_USER_ID);

        verify(credentialRepositoryMock).deleteByUserId(OTHER_USER_ID);
    }

    @Test
    void testWhenInternalAuthenticationHasNoUserContext_thenAllowCredentialCheck() {
        var credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
        when(userRepositoryMock.findByEmail(TEST_EMAIL))
                .thenReturn(Optional.of(UserTestDataFactory.createActiveUser()));
        when(credentialRepositoryMock.findByUserId(TEST_USER_ID)).thenReturn(Optional.of(credential));
        when(passwordEncoderMock.matches(TEST_PASSWORD, TEST_PASSWORD_HASH)).thenReturn(true);

        assertEquals(Optional.of(TEST_USER_ID), passwordService.authenticate(TEST_EMAIL, TEST_PASSWORD));
    }

    @ParameterizedTest
    @MethodSource("administratorOperations")
    void testWhenMemberHasPasswordScopes_thenDenyAdministratorOperation(
            String operationName, Consumer<PasswordCredentialUseCase> operation) {
        authenticate(TenantRole.MEMBER, PASSWORDS_VERIFY, PASSWORDS_CHANGE, PASSWORDS_RESET);

        var exception = assertThrows(AccessDeniedException.class,
                () -> operation.accept(passwordService), operationName);

        assertFalse(exception instanceof InsufficientScopeException);
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("scopedOperations")
    void testWhenOwnerLacksRequiredScope_thenDenyBeforeCallingDependencies(
            String operationName, JanusApiScope scope, Consumer<PasswordCredentialUseCase> operation) {
        authenticate(TenantRole.OWNER);

        var exception = assertThrows(InsufficientScopeException.class,
                () -> operation.accept(passwordService), operationName);

        assertEquals(scope, exception.getRequiredScope());
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("scopedOperations")
    void testWhenOwnerHasUnrelatedScope_thenDenyBeforeCallingDependencies(
            String operationName, JanusApiScope scope, Consumer<PasswordCredentialUseCase> operation) {
        authenticate(TenantRole.OWNER, USERS_WRITE);

        var exception = assertThrows(InsufficientScopeException.class,
                () -> operation.accept(passwordService), operationName);

        assertEquals(scope, exception.getRequiredScope());
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void testWhenAuthenticationMissing_thenDenyBeforeCallingDependencies(
            String operationName, Consumer<PasswordCredentialUseCase> operation) {
        var exception = assertThrows(RuntimeException.class, () -> operation.accept(passwordService), operationName);

        assertInstanceOf(AuthenticationCredentialsNotFoundException.class,
                NestedExceptionUtils.getMostSpecificCause(exception));
        assertNoDependenciesCalled();
    }

    @ParameterizedTest
    @MethodSource("scopedOperations")
    void testWhenAuthenticationNotAuthenticated_thenDenyDespiteRoleAndScopes(
            String operationName, JanusApiScope scope, Consumer<PasswordCredentialUseCase> operation) {
        authenticate(TenantRole.OWNER, scope);
        SecurityContextHolder.getContext().getAuthentication().setAuthenticated(false);

        var exception = assertThrows(AccessDeniedException.class,
                () -> operation.accept(passwordService), operationName);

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
        verifyNoInteractions(userRepositoryMock, credentialRepositoryMock, passwordEncoderMock);
    }

    private static Stream<TenantRole> ordinaryRoles() {
        return Stream.of(null, TenantRole.MEMBER);
    }

    private static Stream<TenantRole> administratorRoles() {
        return Stream.of(TenantRole.ADMIN, TenantRole.OWNER);
    }

    private static Stream<TenantRole> callerRoles() {
        return Stream.of(null, TenantRole.MEMBER, TenantRole.ADMIN, TenantRole.OWNER);
    }

    private static Stream<Arguments> administratorOperations() {
        return Stream.of(
                operation(CREATE_CREDENTIAL,
                        service -> service.createPasswordCredential(TEST_USER_ID, TEST_PASSWORD, true)),
                operation(RESET_PASSWORD, service -> service.resetPassword(TEST_USER_ID, TEST_NEW_PASSWORD)),
                operation(DELETE_CREDENTIAL, service -> service.deletePasswordCredential(TEST_USER_ID)));
    }

    private static Stream<Arguments> scopedOperations() {
        return Stream.of(
                scopedOperation(VERIFY_PASSWORD, PASSWORDS_VERIFY,
                        service -> service.verifyPassword(TEST_USER_ID, TEST_PASSWORD)),
                scopedOperation(CHANGE_PASSWORD, PASSWORDS_CHANGE,
                        service -> service.changePassword(TEST_USER_ID, TEST_PASSWORD, TEST_NEW_PASSWORD)),
                scopedOperation(RESET_PASSWORD, PASSWORDS_RESET,
                        service -> service.resetPassword(OTHER_USER_ID, TEST_NEW_PASSWORD)));
    }

    private static Stream<Arguments> protectedOperations() {
        return Stream.of(
                operation(CREATE_CREDENTIAL,
                        service -> service.createPasswordCredential(TEST_USER_ID, TEST_PASSWORD, true)),
                operation(VERIFY_PASSWORD, service -> service.verifyPassword(TEST_USER_ID, TEST_PASSWORD)),
                operation(CHANGE_PASSWORD,
                        service -> service.changePassword(TEST_USER_ID, TEST_PASSWORD, TEST_NEW_PASSWORD)),
                operation(RESET_PASSWORD, service -> service.resetPassword(OTHER_USER_ID, TEST_NEW_PASSWORD)),
                operation(DELETE_CREDENTIAL, service -> service.deletePasswordCredential(TEST_USER_ID)));
    }

    private static Arguments operation(String name, Consumer<PasswordCredentialUseCase> action) {
        return Arguments.of(name, action);
    }

    private static Arguments scopedOperation(String name, JanusApiScope scope,
                                            Consumer<PasswordCredentialUseCase> action) {
        return Arguments.of(name, scope, action);
    }
}
