package janus.auth.oauth2.client.application.service;

import janus.auth.oauth2.client.application.mapper.RegisteredClientMapper;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientUpdateInput;
import janus.auth.oauth2.client.domain.exception.RegisteredClientError;
import janus.auth.oauth2.client.domain.exception.RegisteredClientException;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CALLBACK;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_ID;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.ISSUED_AT;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.OPENID;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.PROFILE;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.SCOPE;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.SECRET_EXPIRES_AT;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.SECRET_HASH;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_CALLBACK;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_DESCRIPTION;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_URI;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createClient;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createMetadataUpdate;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createUpdateWithoutOptionalMetadata;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class RegisteredClientManagementServiceTest {

    private static final UUID ENTITY_ID = UUID.fromString("8af0fa38-15ee-416c-a058-a3bb58d58082");
    private static final UUID TENANT_ID = UUID.fromString("d865afbf-cb14-417a-ae80-340410688f88");
    private static final String EMPTY = "";
    private static final String RELATIVE_CALLBACK = "/callback";
    private static final String FRAGMENT_CALLBACK = CALLBACK + "#fragment";
    private static final String RESERVED_CALLBACK = CALLBACK + "?code=existing";
    private static final String INVALID_SCOPE = "openid  profile";
    private static final String INVALID_CLIENT_URI = "ftp://client.example.test";

    @Mock
    private RegisteredClientRepository repositoryMock;
    @Mock
    private PasswordEncoder passwordEncoderMock;

    private final RegisteredClientMapper mapper = Mappers.getMapper(RegisteredClientMapper.class);
    private RegisteredClientService service;

    @BeforeEach
    void setUp() {
        service = new RegisteredClientService(repositoryMock, mapper, passwordEncoderMock);
    }

    @Test
    void testWhenMetadataReplaced_thenPreserveIdentityCredentialsStatusAndGrants() {
        var original = createClient(ENTITY_ID, TENANT_ID, CLIENT_ID, CLIENT_NAME);
        var input = createMetadataUpdate();
        when(repositoryMock.findByClientId(CLIENT_ID)).thenReturn(Optional.of(original));
        when(repositoryMock.updateMetadata(any())).thenAnswer(returnsFirstArg());

        var result = service.updateClient(CLIENT_ID, input);

        var captor = ArgumentCaptor.forClass(RegisteredClient.class);
        verify(repositoryMock).updateMetadata(captor.capture());
        var updated = captor.getValue();
        assertEquals(ENTITY_ID, updated.getId());
        assertEquals(TENANT_ID, updated.getTenantId());
        assertEquals(ISSUED_AT, updated.getClientIdIssuedAt());
        assertEquals(CLIENT_ID, updated.getClientId());
        assertEquals(original.getType(), updated.getType());
        assertEquals(original.getAuthenticationMethod(), updated.getAuthenticationMethod());
        assertEquals(original.getStatus(), updated.getStatus());
        assertEquals(SECRET_HASH, updated.getClientSecretHash());
        assertEquals(SECRET_EXPIRES_AT, updated.getClientSecretExpiresAt());
        assertEquals(original.getGrantTypes(), updated.getGrantTypes());
        assertEquals(original.getResponseTypes(), updated.getResponseTypes());
        assertEquals(input.redirectUris(), updated.getRedirectUris());
        assertEquals(UPDATED_NAME, updated.getClientName());
        assertEquals(UPDATED_URI, updated.getClientUri());
        assertEquals(UPDATED_DESCRIPTION, updated.getDescription());
        assertEquals(Set.of(OPENID, PROFILE), updated.getScopes());
        assertEquals(UPDATED_NAME, result.clientName());
        assertEquals(input.redirectUris(), result.redirectUris());
        assertEquals(SCOPE, result.scope());
        assertEquals(CLIENT_NAME, original.getClientName());
        assertEquals(Set.of(CALLBACK), original.getRedirectUris());
        verifyNoInteractions(passwordEncoderMock);
        verify(repositoryMock, never()).save(any());
    }

    @Test
    void testWhenOptionalMetadataOmitted_thenClearItRatherThanKeepPreviousValues() {
        when(repositoryMock.findByClientId(CLIENT_ID))
                .thenReturn(Optional.of(createClient(ENTITY_ID, TENANT_ID, CLIENT_ID, CLIENT_NAME)));
        when(repositoryMock.updateMetadata(any())).thenAnswer(returnsFirstArg());

        var result = service.updateClient(CLIENT_ID, createUpdateWithoutOptionalMetadata());

        assertNull(result.clientName());
        assertNull(result.clientUri());
        assertNull(result.scope());
        assertNull(result.description());
        assertEquals(Set.of(UPDATED_CALLBACK), result.redirectUris());
        var captor = ArgumentCaptor.forClass(RegisteredClient.class);
        verify(repositoryMock).updateMetadata(captor.capture());
        assertTrue(captor.getValue().getScopes().isEmpty());
        verifyNoInteractions(passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("invalidUpdates")
    void testWhenUpdateMetadataInvalid_thenRejectWithoutWriting(
            RegisteredClientUpdateInput input, RegisteredClientError error) {
        when(repositoryMock.findByClientId(CLIENT_ID))
                .thenReturn(Optional.of(createClient(ENTITY_ID, TENANT_ID, CLIENT_ID, CLIENT_NAME)));

        var exception = assertThrows(RegisteredClientException.class, () -> service.updateClient(CLIENT_ID, input));

        assertEquals(error.value(), exception.getErrorCode());
        verify(repositoryMock, never()).updateMetadata(any());
        verify(repositoryMock, never()).save(any());
        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenClientCredentialsClientClearsRedirects_thenAcceptEmptySet() {
        var original = RegisteredClient.builder()
                .clientId(CLIENT_ID)
                .authenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .grantTypes(Set.of(GrantType.CLIENT_CREDENTIALS))
                .responseTypes(Set.of())
                .scopes(Set.of())
                .build();
        when(repositoryMock.findByClientId(CLIENT_ID)).thenReturn(Optional.of(original));
        when(repositoryMock.updateMetadata(any())).thenAnswer(returnsFirstArg());

        var result = service.updateClient(CLIENT_ID,
                new RegisteredClientUpdateInput(Set.of(), null, null, null, null));

        assertTrue(result.redirectUris().isEmpty());
        assertEquals(Set.of(GrantType.CLIENT_CREDENTIALS), result.grantTypes());
    }

    @Test
    void testWhenClientMissing_thenRejectDetailAndUpdateWithoutWriting() {
        when(repositoryMock.findByClientId(CLIENT_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.getClient(CLIENT_ID));
        assertThrows(ResourceNotFoundException.class, () -> service.updateClient(CLIENT_ID, createMetadataUpdate()));

        verify(repositoryMock, never()).updateMetadata(any());
        verifyNoInteractions(passwordEncoderMock);
    }

    private static Stream<Arguments> invalidUpdates() {
        return Stream.of(
                Arguments.of(new RegisteredClientUpdateInput(Set.of(), null, null, null, null),
                        RegisteredClientError.INVALID_REDIRECT_URI),
                Arguments.of(new RegisteredClientUpdateInput(Set.of(RELATIVE_CALLBACK), null, null, null, null),
                        RegisteredClientError.INVALID_REDIRECT_URI),
                Arguments.of(new RegisteredClientUpdateInput(Set.of(FRAGMENT_CALLBACK), null, null, null, null),
                        RegisteredClientError.INVALID_REDIRECT_URI),
                Arguments.of(new RegisteredClientUpdateInput(Set.of(RESERVED_CALLBACK), null, null, null, null),
                        RegisteredClientError.INVALID_REDIRECT_URI),
                Arguments.of(new RegisteredClientUpdateInput(Set.of(CALLBACK), null, INVALID_CLIENT_URI, null, null),
                        RegisteredClientError.INVALID_CLIENT_METADATA),
                Arguments.of(new RegisteredClientUpdateInput(Set.of(CALLBACK), null, EMPTY, null, null),
                        RegisteredClientError.INVALID_CLIENT_METADATA),
                Arguments.of(new RegisteredClientUpdateInput(Set.of(CALLBACK), null, null, INVALID_SCOPE, null),
                        RegisteredClientError.INVALID_CLIENT_METADATA),
                Arguments.of(new RegisteredClientUpdateInput(Set.of(CALLBACK), null, null, EMPTY, null),
                        RegisteredClientError.INVALID_CLIENT_METADATA));
    }
}
