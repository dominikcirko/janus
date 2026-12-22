package janus.auth.registration.application.service;

import janus.auth.oauth2.client.application.port.out.ClientTenantLookup;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.registration.application.port.out.UserRegistrar;
import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;
import janus.common.TenantContext;
import janus.common.exceptionhandler.JanusBaseException;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.stream.Stream;

import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.OTHER_TENANT_ID;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.TEST_EMAIL;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.TEST_TENANT_ID;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.TEST_USER_ID;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createInputWithEmail;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createInputWithMetadata;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createInputWithPassword;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createInputWithoutProfile;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createValidInput;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class UserRegistrationServiceTest {

    private static final String EMAIL_REQUIRED_MESSAGE = "User email must not be null or blank";
    private static final String PASSWORD_REQUIRED_MESSAGE = "User password must not be null or blank";
    private static final String INVALID_CLIENT_MESSAGE = "Invalid client_id";
    private static final String UNAVAILABLE_MESSAGE = "Service unavailable";

    @Mock
    private ClientTenantLookup tenantLookupMock;
    @Mock
    private RegisteredClientRepository clientRepositoryMock;
    @Mock
    private UserRegistrar userRegistrarMock;

    private UserRegistrationService service;
    private RegisteredClient activeClient;

    @BeforeEach
    void setUp() {
        service = new UserRegistrationService(new ClientTenantResolver(tenantLookupMock),
                clientRepositoryMock, userRegistrarMock);
        activeClient = RegisteredClient.builder().clientId(TEST_CLIENT_ID).tenantId(TEST_TENANT_ID)
                .status(ClientStatus.ACTIVE).build();
    }

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource("validInputs")
    void testWhenRegistrationValid_thenResolveClientAndBindTenantBeforeRepositoryAndRegistrar(
            UserRegistrationInput input) {
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenAnswer(invocation -> {
            assertFalse(TenantContext.isBound());
            return Optional.of(TEST_TENANT_ID);
        });
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenAnswer(invocation -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return Optional.of(activeClient);
        });
        when(userRegistrarMock.register(TEST_TENANT_ID, input)).thenAnswer(invocation -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return TEST_USER_ID;
        });

        assertEquals(TEST_USER_ID, service.register(TEST_CLIENT_ID, input));

        var order = inOrder(tenantLookupMock, clientRepositoryMock, userRegistrarMock);
        order.verify(tenantLookupMock).findTenantIdByClientId(TEST_CLIENT_ID);
        order.verify(clientRepositoryMock).findByClientId(TEST_CLIENT_ID);
        order.verify(userRegistrarMock).register(TEST_TENANT_ID, input);
        order.verifyNoMoreInteractions();
    }

    private static Stream<UserRegistrationInput> validInputs() {
        return Stream.of(createValidInput(), createInputWithoutProfile());
    }

    @ParameterizedTest
    @MethodSource("invalidInputs")
    void testWhenRegistrationDetailsInvalid_thenRejectBeforeClientLookup(
            UserRegistrationInput input, String expectedMessage) {
        var failure = assertThrows(InvalidRequestException.class, () -> service.register(TEST_CLIENT_ID, input));

        assertEquals(expectedMessage, failure.getMessage());
        verifyNoInteractions(tenantLookupMock, clientRepositoryMock, userRegistrarMock);
    }

    private static Stream<Arguments> invalidInputs() {
        return Stream.concat(
                Stream.of(Arguments.of(null, "User registration details are required"),
                        Arguments.of(createInputWithMetadata(null), "User metadata must not be null")),
                blankValues().flatMap(value -> Stream.of(
                        Arguments.of(createInputWithEmail(value), EMAIL_REQUIRED_MESSAGE),
                        Arguments.of(createInputWithPassword(value), PASSWORD_REQUIRED_MESSAGE))));
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenClientIdMissingOrBlank_thenRejectBeforeOutboundCalls(String clientId) {
        var input = createValidInput();
        assertThrows(InvalidRequestException.class, () -> service.register(clientId, input));

        verifyNoInteractions(tenantLookupMock, clientRepositoryMock, userRegistrarMock);
    }

    private static Stream<String> blankValues() {
        return Stream.of(null, "", " ", "\u2003");
    }

    @Test
    void testWhenClientUnknown_thenRejectBeforeTenantScopedLookup() {
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.empty());

        var input = createValidInput();
        var failure = assertThrows(InvalidRequestException.class,
                () -> service.register(TEST_CLIENT_ID, input));

        assertEquals(INVALID_CLIENT_MESSAGE, failure.getMessage());
        verifyNoInteractions(clientRepositoryMock, userRegistrarMock);
    }

    @Test
    void testWhenResolvedClientNoLongerExists_thenRejectWithoutRegistration() {
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.empty());

        var input = createValidInput();
        var failure = assertThrows(InvalidRequestException.class,
                () -> service.register(TEST_CLIENT_ID, input));

        assertEquals(INVALID_CLIENT_MESSAGE, failure.getMessage());
        verifyNoInteractions(userRegistrarMock);
    }

    @Test
    void testWhenClientDisabled_thenRejectWithoutRegistration() {
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(
                RegisteredClient.builder().clientId(TEST_CLIENT_ID).status(ClientStatus.DISABLED).build()));

        var input = createValidInput();
        var failure = assertThrows(ForbiddenException.class,
                () -> service.register(TEST_CLIENT_ID, input));

        assertEquals("Client is not active", failure.getMessage());
        verifyNoInteractions(userRegistrarMock);
    }

    @Test
    void testWhenTenantLookupFails_thenPropagateWithoutRepositoryOrRegistration() {
        var unavailable = new InvalidServiceResponseException(UNAVAILABLE_MESSAGE);
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenThrow(unavailable);

        var input = createValidInput();
        assertSame(unavailable, assertThrows(InvalidServiceResponseException.class,
                () -> service.register(TEST_CLIENT_ID, input)));

        verifyNoInteractions(clientRepositoryMock, userRegistrarMock);
    }

    @Test
    void testWhenClientRepositoryFails_thenReleaseTenantWithoutRegistration() {
        var unavailable = new InvalidServiceResponseException(UNAVAILABLE_MESSAGE);
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenThrow(unavailable);

        var input = createValidInput();
        assertSame(unavailable, assertThrows(InvalidServiceResponseException.class,
                () -> service.register(TEST_CLIENT_ID, input)));

        verifyNoInteractions(userRegistrarMock);
    }

    @ParameterizedTest
    @MethodSource("registrationFailures")
    void testWhenRegistrarFails_thenPropagateFailureAndReleaseTenant(JanusBaseException expectedFailure) {
        var input = createValidInput();
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(activeClient));
        when(userRegistrarMock.register(TEST_TENANT_ID, input)).thenAnswer(invocation -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            throw expectedFailure;
        });

        assertSame(expectedFailure,
                assertThrows(expectedFailure.getClass(), () -> service.register(TEST_CLIENT_ID, input)));
    }

    private static Stream<JanusBaseException> registrationFailures() {
        return Stream.of(new ResourceAlreadyExistsException("User", "email", TEST_EMAIL),
                new InvalidServiceResponseException(UNAVAILABLE_MESSAGE));
    }

    @Test
    void testWhenCallerTenantMatchesClient_thenRetainCallerContextAfterRegistration() {
        var input = createValidInput();
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(activeClient));
        when(userRegistrarMock.register(TEST_TENANT_ID, input)).thenReturn(TEST_USER_ID);

        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            assertEquals(TEST_USER_ID, service.register(TEST_CLIENT_ID, input));
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });
    }

    @Test
    void testWhenCallerTenantDiffersFromClient_thenRejectAndRetainCallerContext() {
        when(tenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            var input = createValidInput();
            assertThrows(InvalidRequestException.class, () -> service.register(TEST_CLIENT_ID, input));
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });

        verifyNoInteractions(clientRepositoryMock, userRegistrarMock);
    }
}
