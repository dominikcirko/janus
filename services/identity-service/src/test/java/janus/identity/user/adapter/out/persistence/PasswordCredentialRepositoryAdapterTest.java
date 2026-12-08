package janus.identity.user.adapter.out.persistence;

import jakarta.persistence.EntityManager;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.identity.user.adapter.out.persistence.entity.PasswordCredentialEntity;
import janus.identity.user.adapter.out.persistence.entity.UserEntity;
import janus.identity.user.adapter.out.persistence.mapper.PasswordCredentialPersistenceMapper;
import janus.identity.user.application.port.usecase.model.PasswordCredential;
import janus.identity.user.domain.type.UserStatus;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_NEW_PASSWORD_HASH;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD_HASH;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class PasswordCredentialRepositoryAdapterTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Instant USER_CREATED_AT = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant USER_UPDATED_AT = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant NEW_PASSWORD_CHANGED_AT = Instant.parse("2026-12-09T00:00:00Z");
    private static final String USER_NOT_FOUND_MESSAGE = "User not found with id: '%s'".formatted(TEST_USER_ID);
    private static final String CREDENTIAL_NOT_FOUND_MESSAGE =
            "Password credential not found with userId: '%s'".formatted(TEST_USER_ID);

    @Mock
    private JpaPasswordCredentialRepository credentialRepositoryMock;
    @Mock
    private JpaUserRepository userRepositoryMock;
    @Mock
    private EntityManager entityManagerMock;

    private final PasswordCredentialPersistenceMapper mapper =
            Mappers.getMapper(PasswordCredentialPersistenceMapper.class);

    private PasswordCredentialRepositoryAdapter repositoryAdapter;
    private UserEntity userEntity;
    private PasswordCredential credential;

    @BeforeEach
    void setUp() {
        repositoryAdapter = new PasswordCredentialRepositoryAdapter(
                credentialRepositoryMock, userRepositoryMock, mapper, entityManagerMock);
        userEntity = UserEntity.builder()
                .id(TEST_USER_ID)
                .tenantId(TEST_TENANT_ID)
                .status(UserStatus.ACTIVE)
                .email(TEST_EMAIL)
                .createdAt(USER_CREATED_AT)
                .updatedAt(USER_UPDATED_AT)
                .build();
        credential = UserTestDataFactory.createPasswordCredential(TEST_USER_ID);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testWhenUserExists_thenPersistNewCredentialWithUserAssociation(boolean mustChangePassword) {
        var input = PasswordCredential.builder()
                .userId(TEST_USER_ID)
                .passwordHash(credential.getPasswordHash())
                .passwordChangedAt(credential.getPasswordChangedAt())
                .mustChangePassword(mustChangePassword)
                .build();
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userEntity));

        repositoryAdapter.create(input);

        var entityCaptor = ArgumentCaptor.forClass(PasswordCredentialEntity.class);
        verify(entityManagerMock).persist(entityCaptor.capture());
        var entity = entityCaptor.getValue();
        assertSame(userEntity, entity.getUser());
        assertEquals(input.getPasswordHash(), entity.getPasswordHash());
        assertEquals(input.getPasswordChangedAt(), entity.getPasswordChangedAt());
        assertEquals(mustChangePassword, entity.isMustChangePassword());
        assertNull(entity.getId());
        assertNull(entity.getCreatedAt());
        assertNull(entity.getUpdatedAt());
        verifyNoInteractions(credentialRepositoryMock);
    }

    @Test
    void testWhenUserMissing_thenRejectCredentialCreation() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        var failure = assertThrows(ResourceNotFoundException.class, () -> repositoryAdapter.create(credential));

        assertEquals(USER_NOT_FOUND_MESSAGE, failure.getMessage());
        verifyNoInteractions(credentialRepositoryMock, entityManagerMock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testWhenCredentialExists_thenUpdateManagedEntityAndKeepUserAssociation(boolean mustChangePassword) {
        var existingEntity = PasswordCredentialEntity.builder()
                .id(TEST_USER_ID)
                .user(userEntity)
                .passwordHash(TEST_PASSWORD_HASH)
                .passwordChangedAt(credential.getPasswordChangedAt())
                .mustChangePassword(!mustChangePassword)
                .createdAt(USER_CREATED_AT)
                .build();
        var input = PasswordCredential.builder()
                .userId(TEST_USER_ID)
                .passwordHash(TEST_NEW_PASSWORD_HASH)
                .passwordChangedAt(NEW_PASSWORD_CHANGED_AT)
                .mustChangePassword(mustChangePassword)
                .build();
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userEntity));
        when(credentialRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(existingEntity));

        repositoryAdapter.update(input);

        assertEquals(TEST_NEW_PASSWORD_HASH, existingEntity.getPasswordHash());
        assertEquals(NEW_PASSWORD_CHANGED_AT, existingEntity.getPasswordChangedAt());
        assertEquals(mustChangePassword, existingEntity.isMustChangePassword());
        assertEquals(TEST_USER_ID, existingEntity.getId());
        assertSame(userEntity, existingEntity.getUser());
        assertEquals(USER_CREATED_AT, existingEntity.getCreatedAt());
        verifyNoInteractions(entityManagerMock);
    }

    @Test
    void testWhenUserMissing_thenRejectCredentialUpdate() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        var failure = assertThrows(ResourceNotFoundException.class, () -> repositoryAdapter.update(credential));

        assertEquals(USER_NOT_FOUND_MESSAGE, failure.getMessage());
        verifyNoInteractions(credentialRepositoryMock, entityManagerMock);
    }

    @Test
    void testWhenCredentialMissing_thenRejectUpdate() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userEntity));
        when(credentialRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        var failure = assertThrows(ResourceNotFoundException.class, () -> repositoryAdapter.update(credential));

        assertEquals(CREDENTIAL_NOT_FOUND_MESSAGE, failure.getMessage());
        verifyNoInteractions(entityManagerMock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testWhenUserAndCredentialExist_thenReturnMappedCredential(boolean mustChangePassword) {
        var entity = PasswordCredentialEntity.builder()
                .id(TEST_USER_ID)
                .user(userEntity)
                .passwordHash(TEST_PASSWORD_HASH)
                .passwordChangedAt(credential.getPasswordChangedAt())
                .mustChangePassword(mustChangePassword)
                .build();
        var expected = PasswordCredential.builder()
                .userId(TEST_USER_ID)
                .passwordHash(TEST_PASSWORD_HASH)
                .passwordChangedAt(credential.getPasswordChangedAt())
                .mustChangePassword(mustChangePassword)
                .build();
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userEntity));
        when(credentialRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(entity));

        var result = repositoryAdapter.findByUserId(TEST_USER_ID);

        assertEquals(Optional.of(expected), result);
        verifyNoInteractions(entityManagerMock);
    }

    @Test
    void testWhenUserMissing_thenReturnNoCredential() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        assertTrue(repositoryAdapter.findByUserId(TEST_USER_ID).isEmpty());

        verifyNoInteractions(credentialRepositoryMock, entityManagerMock);
    }

    @Test
    void testWhenUserExistsButCredentialMissing_thenReturnNoCredential() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userEntity));
        when(credentialRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        assertTrue(repositoryAdapter.findByUserId(TEST_USER_ID).isEmpty());

        verifyNoInteractions(entityManagerMock);
    }

    @Test
    void testWhenUserMissing_thenReportNoCredential() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        assertFalse(repositoryAdapter.existsByUserId(TEST_USER_ID));

        verifyNoInteractions(credentialRepositoryMock, entityManagerMock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testWhenUserExists_thenReportWhetherCredentialExists(boolean credentialExists) {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userEntity));
        when(credentialRepositoryMock.existsById(TEST_USER_ID)).thenReturn(credentialExists);

        assertEquals(credentialExists, repositoryAdapter.existsByUserId(TEST_USER_ID));

        verifyNoInteractions(entityManagerMock);
    }

    @Test
    void testWhenUserMissing_thenSkipCredentialDeletion() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.empty());

        repositoryAdapter.deleteByUserId(TEST_USER_ID);

        verifyNoInteractions(credentialRepositoryMock, entityManagerMock);
    }

    @Test
    void testWhenUserExists_thenDeleteThatUsersCredential() {
        when(userRepositoryMock.findById(TEST_USER_ID)).thenReturn(Optional.of(userEntity));

        repositoryAdapter.deleteByUserId(TEST_USER_ID);

        verify(credentialRepositoryMock).deleteById(TEST_USER_ID);
        verifyNoInteractions(entityManagerMock);
    }
}
