package janus.auth.oauth2.client.application.service;

import janus.auth.oauth2.client.application.mapper.RegisteredClientMapperImpl;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.RegisteredClientUseCase;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientMetadataOutput;
import janus.auth.oauth2.client.application.service.testhelper.RegisteredClientServiceSecurityTestConfig;
import janus.common.security.authorization.JanusApiScope;
import janus.common.security.authorization.exception.InsufficientScopeException;
import janus.common.tenancy.TenantRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CALLBACK;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_ID;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.SCOPE;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_CALLBACK;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createClient;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createMetadataUpdate;
import static janus.common.security.authorization.JanusApiScope.CLIENTS_READ;
import static janus.common.security.authorization.JanusApiScope.CLIENTS_WRITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig({RegisteredClientServiceSecurityTestConfig.class, RegisteredClientMapperImpl.class})
public class RegisteredClientManagementSecurityIntegrationTest {

    private static final UUID USER_ID = UUID.fromString("a29c47b0-ff77-4374-a5fc-3ab9634b0336");
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final int FIRST_PAGE = 0;
    private static final int ONE_CLIENT = 1;
    private static final PageRequest PAGE = PageRequest.of(FIRST_PAGE, ONE_CLIENT);
    private static final List<Operation> OPERATIONS = List.of(Operation.values());
    private static final List<TenantRole> ADMINISTRATORS = List.of(TenantRole.ADMIN, TenantRole.OWNER);
    private static final List<TenantRole> UNAUTHORIZED_ROLES = Arrays.asList(TenantRole.MEMBER, null);

    @Autowired
    private RegisteredClientUseCase service;

    @MockitoBean
    private RegisteredClientRepository repositoryMock;
    @MockitoBean
    private PasswordEncoder passwordEncoderMock;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @MethodSource("administratorsAndOperations")
    void testWhenAdministratorLacksRequiredScope_thenDenyBeforeReadingOrWritingClients(
            TenantRole role, Operation operation) {
        authenticate(role);

        var exception = assertThrows(InsufficientScopeException.class, () -> invoke(operation));

        assertEquals(operation.scope, exception.getRequiredScope());
        verifyNoInteractions(repositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("administratorsAndOperations")
    void testWhenAdministratorHasOppositeClientScope_thenDenyOperation(TenantRole role, Operation operation) {
        authenticate(role, operation.scope == CLIENTS_READ ? CLIENTS_WRITE : CLIENTS_READ);

        var exception = assertThrows(InsufficientScopeException.class, () -> invoke(operation));

        assertEquals(operation.scope, exception.getRequiredScope());
        verifyNoInteractions(repositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("unauthorizedRolesAndOperations")
    void testWhenScopePresentWithoutAdministratorRole_thenDenyOperation(TenantRole role, Operation operation) {
        authenticate(role, operation.scope);

        assertThrows(AccessDeniedException.class, () -> invoke(operation));

        verifyNoInteractions(repositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @FieldSource("OPERATIONS")
    void testWhenAuthenticationMissing_thenDenyOperation(Operation operation) {
        SecurityContextHolder.clearContext();

        var exception = assertThrows(RuntimeException.class, () -> invoke(operation));

        assertInstanceOf(AuthenticationCredentialsNotFoundException.class,
                NestedExceptionUtils.getMostSpecificCause(exception));
        verifyNoInteractions(repositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @FieldSource("OPERATIONS")
    void testWhenAuthenticationNotTrustedDespiteRoleAndScope_thenDenyOperation(Operation operation) {
        var authentication = authenticate(TenantRole.ADMIN, operation.scope);
        authentication.setAuthenticated(false);

        assertThrows(AccessDeniedException.class, () -> invoke(operation));

        verifyNoInteractions(repositoryMock, passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("administratorsAndOperations")
    void testWhenAdministratorHasRequiredScope_thenReturnClientMetadata(TenantRole role, Operation operation) {
        authenticate(role, operation.scope);
        var client = createClient(UUID.randomUUID(), UUID.randomUUID(), CLIENT_ID, CLIENT_NAME);
        if (operation == Operation.LIST) {
            when(repositoryMock.findAll(PAGE)).thenReturn(new PageImpl<>(List.of(client), PAGE, ONE_CLIENT));
        } else {
            when(repositoryMock.findByClientId(CLIENT_ID)).thenReturn(Optional.of(client));
        }
        if (operation == Operation.UPDATE) {
            when(repositoryMock.updateMetadata(any())).thenAnswer(returnsFirstArg());
        }

        var result = invoke(operation);

        assertEquals(CLIENT_ID, result.clientId());
        assertEquals(operation == Operation.UPDATE ? UPDATED_NAME : CLIENT_NAME, result.clientName());
        assertEquals(operation == Operation.UPDATE ? Set.of(UPDATED_CALLBACK) : Set.of(CALLBACK), result.redirectUris());
        assertEquals(SCOPE, result.scope());
        assertEquals(client.getStatus(), result.status());
        verifyNoInteractions(passwordEncoderMock);
    }

    private RegisteredClientMetadataOutput invoke(Operation operation) {
        return switch (operation) {
            case LIST -> service.getClients(PAGE).getContent().getFirst();
            case DETAIL -> service.getClient(CLIENT_ID);
            case UPDATE -> service.updateClient(CLIENT_ID, createMetadataUpdate());
        };
    }

    private PreAuthenticatedAuthenticationToken authenticate(TenantRole role, JanusApiScope... scopes) {
        var authorities = new ArrayList<SimpleGrantedAuthority>();
        if (role != null) {
            authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + role.name()));
        }
        for (var scope : scopes) {
            authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + scope.value()));
        }
        var authentication = new PreAuthenticatedAuthenticationToken(USER_ID, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return authentication;
    }

    private static Stream<Arguments> administratorsAndOperations() {
        return ADMINISTRATORS.stream().flatMap(role -> OPERATIONS.stream().map(operation -> Arguments.of(role, operation)));
    }

    private static Stream<Arguments> unauthorizedRolesAndOperations() {
        return UNAUTHORIZED_ROLES.stream().flatMap(role -> OPERATIONS.stream().map(operation -> Arguments.of(role, operation)));
    }

    private enum Operation {
        LIST(CLIENTS_READ), DETAIL(CLIENTS_READ), UPDATE(CLIENTS_WRITE);

        private final JanusApiScope scope;

        Operation(JanusApiScope scope) {
            this.scope = scope;
        }
    }
}
