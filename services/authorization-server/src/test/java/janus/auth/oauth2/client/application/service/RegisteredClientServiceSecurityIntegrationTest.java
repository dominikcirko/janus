package janus.auth.oauth2.client.application.service;

import janus.auth.oauth2.client.application.mapper.RegisteredClientMapper;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.RegisteredClientUseCase;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientOutput;
import janus.auth.oauth2.client.application.service.testhelper.RegisteredClientServiceSecurityTestConfig;
import janus.common.security.authorization.JanusApiScope;
import janus.common.security.authorization.exception.InsufficientScopeException;
import janus.common.tenancy.TenantRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.auth.oauth2.client.testdata.RegisteredClientTestDataFactory.TEST_CLIENT_SECRET_HASH;
import static janus.auth.oauth2.client.testdata.RegisteredClientTestDataFactory.createAuthorizationCodeInputWithoutRedirectUri;
import static janus.auth.oauth2.client.testdata.RegisteredClientTestDataFactory.createValidConfidentialInput;
import static janus.auth.oauth2.client.testdata.RegisteredClientTestDataFactory.createValidPublicInput;
import static janus.common.security.authorization.JanusApiScope.CLIENTS_WRITE;
import static janus.common.security.authorization.JanusApiScope.USERS_WRITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(RegisteredClientServiceSecurityTestConfig.class)
public class RegisteredClientServiceSecurityIntegrationTest {

    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String ANONYMOUS_KEY = "client-registration-security-test";
    private static final String ANONYMOUS_PRINCIPAL = "anonymousUser";
    private static final String ANONYMOUS_AUTHORITY = ROLE_PREFIX + "ANONYMOUS";

    @Autowired
    private RegisteredClientUseCase service;

    @MockitoBean
    private RegisteredClientRepository repositoryMock;
    @MockitoBean
    private RegisteredClientMapper mapperMock;
    @MockitoBean
    private PasswordEncoder passwordEncoderMock;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        assertTrue(AopUtils.isAopProxy(service));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @MethodSource("administrators")
    void testWhenAdministratorLacksClientsWriteScope_thenDenyBeforeValidationAndOutboundCalls(TenantRole role) {
        authenticate(role);

        var input = createAuthorizationCodeInputWithoutRedirectUri();
        var exception = assertThrows(InsufficientScopeException.class,
                () -> service.registerClient(input));

        assertEquals(CLIENTS_WRITE, exception.getRequiredScope());
        verifyNoInteractions(repositoryMock, mapperMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("administrators")
    void testWhenAdministratorHasOnlyUnrelatedScope_thenDenyBeforeValidationAndOutboundCalls(TenantRole role) {
        authenticate(role, USERS_WRITE);

        var input = createAuthorizationCodeInputWithoutRedirectUri();
        var exception = assertThrows(InsufficientScopeException.class,
                () -> service.registerClient(input));

        assertEquals(CLIENTS_WRITE, exception.getRequiredScope());
        verifyNoInteractions(repositoryMock, mapperMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("unauthorizedRoles")
    void testWhenClientsWriteScopeHasNoAdministratorRole_thenDenyBeforeValidationAndOutboundCalls(TenantRole role) {
        authenticate(role, CLIENTS_WRITE);

        var input = createAuthorizationCodeInputWithoutRedirectUri();
        assertThrows(AccessDeniedException.class,
                () -> service.registerClient(input));

        verifyNoInteractions(repositoryMock, mapperMock, passwordEncoderMock);
    }

    @Test
    void testWhenAuthenticationMissing_thenDenyBeforeValidationAndOutboundCalls() {
        var input = createAuthorizationCodeInputWithoutRedirectUri();
        var exception = assertThrows(RuntimeException.class,
                () -> service.registerClient(input));

        assertInstanceOf(AuthenticationCredentialsNotFoundException.class,
                NestedExceptionUtils.getMostSpecificCause(exception));
        verifyNoInteractions(repositoryMock, mapperMock, passwordEncoderMock);
    }

    @Test
    void testWhenAnonymous_thenDenyBeforeValidationAndOutboundCalls() {
        var authentication = new AnonymousAuthenticationToken(ANONYMOUS_KEY, ANONYMOUS_PRINCIPAL,
                List.of(new SimpleGrantedAuthority(ANONYMOUS_AUTHORITY)));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        var input = createAuthorizationCodeInputWithoutRedirectUri();
        var exception = assertThrows(InsufficientScopeException.class,
                () -> service.registerClient(input));

        assertEquals(CLIENTS_WRITE, exception.getRequiredScope());
        verifyNoInteractions(repositoryMock, mapperMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("administrators")
    void testWhenAdministratorNotAuthenticatedDespiteScope_thenDenyBeforeValidationAndOutboundCalls(TenantRole role) {
        var authentication = authenticate(role, CLIENTS_WRITE);
        authentication.setAuthenticated(false);

        var input = createAuthorizationCodeInputWithoutRedirectUri();
        assertThrows(AccessDeniedException.class,
                () -> service.registerClient(input));

        verifyNoInteractions(repositoryMock, mapperMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("administrators")
    void testWhenAdministratorHasClientsWriteScope_thenAllowPublicRegistration(TenantRole role) {
        authenticate(role, CLIENTS_WRITE);
        var input = createValidPublicInput();
        var mappedClient = mock(RegisteredClient.class);
        var savedClient = mock(RegisteredClient.class);
        var output = mock(RegisteredClientOutput.class);
        when(mapperMock.toClient(same(input), anyString(), isNull())).thenReturn(mappedClient);
        when(repositoryMock.save(mappedClient)).thenReturn(savedClient);
        when(mapperMock.toOutput(savedClient, null)).thenReturn(output);

        assertSame(output, service.registerClient(input));

        verify(mapperMock).toClient(same(input), anyString(), isNull());
        verify(repositoryMock).save(mappedClient);
        verify(mapperMock).toOutput(savedClient, null);
        verifyNoInteractions(passwordEncoderMock);
        verifyNoMoreInteractions(repositoryMock, mapperMock);
    }

    @ParameterizedTest
    @MethodSource("administrators")
    void testWhenAdministratorHasClientsWriteScope_thenAllowConfidentialRegistration(TenantRole role) {
        authenticate(role, CLIENTS_WRITE);
        var input = createValidConfidentialInput();
        var mappedClient = mock(RegisteredClient.class);
        var savedClient = mock(RegisteredClient.class);
        var output = mock(RegisteredClientOutput.class);
        when(passwordEncoderMock.encode(anyString())).thenReturn(TEST_CLIENT_SECRET_HASH);
        when(mapperMock.toClient(same(input), anyString(), eq(TEST_CLIENT_SECRET_HASH))).thenReturn(mappedClient);
        when(repositoryMock.save(mappedClient)).thenReturn(savedClient);
        when(mapperMock.toOutput(same(savedClient), anyString())).thenReturn(output);

        assertSame(output, service.registerClient(input));

        verify(passwordEncoderMock).encode(anyString());
        verify(mapperMock).toClient(same(input), anyString(), eq(TEST_CLIENT_SECRET_HASH));
        verify(repositoryMock).save(mappedClient);
        verify(mapperMock).toOutput(same(savedClient), anyString());
        verifyNoMoreInteractions(repositoryMock, mapperMock, passwordEncoderMock);
    }

    private PreAuthenticatedAuthenticationToken authenticate(TenantRole role, JanusApiScope... scopes) {
        var authorities = new ArrayList<SimpleGrantedAuthority>();
        if (role != null) {
            authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + role.name()));
        }
        for (var scope : scopes) {
            authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + scope.value()));
        }
        var authentication = new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return authentication;
    }

    private static Stream<TenantRole> administrators() {
        return Stream.of(TenantRole.ADMIN, TenantRole.OWNER);
    }

    private static Stream<TenantRole> unauthorizedRoles() {
        return Stream.of(TenantRole.MEMBER, null);
    }
}
