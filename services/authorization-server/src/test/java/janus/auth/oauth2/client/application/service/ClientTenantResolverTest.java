package janus.auth.oauth2.client.application.service;

import janus.auth.oauth2.client.application.port.out.ClientTenantLookup;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class ClientTenantResolverTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String TEST_CLIENT_ID = "test-client-id";
    private static final String OTHER_CLIENT_ID = "other-client-id";
    private static final String CLIENT_ID_REQUIRED_MESSAGE = "client_id must not be null or blank";
    private static final String INVALID_CLIENT_MESSAGE = "Invalid client_id";
    private static final String TENANT_MISMATCH_MESSAGE = "Client does not belong to the current tenant";
    private static final String STORED_GRANT_REQUIRED_MESSAGE = "Stored grant must identify its client and tenant";
    private static final String GRANT_CLIENT_MISMATCH_MESSAGE = "Grant does not belong to the client";
    private static final String GRANT_TENANT_MISMATCH_MESSAGE = "Grant tenant does not match the registered client";

    @Mock
    private ClientTenantLookup clientTenantLookupMock;

    private ClientTenantResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new ClientTenantResolver(clientTenantLookupMock);
    }

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenClientIdMissingOrBlank_thenRejectBeforeLookup(String clientId) {
        var failure = assertThrows(InvalidRequestException.class, () -> resolver.resolveClientTenant(clientId));

        assertEquals(CLIENT_ID_REQUIRED_MESSAGE, failure.getMessage());
        verifyNoInteractions(clientTenantLookupMock);
    }

    @Test
    void testWhenClientUnknown_thenRejectResolution() {
        when(clientTenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.empty());

        var failure = assertThrows(InvalidRequestException.class, () -> resolver.resolveClientTenant(TEST_CLIENT_ID));

        assertEquals(INVALID_CLIENT_MESSAGE, failure.getMessage());
    }

    @Test
    void testWhenClientKnownWithoutBoundTenant_thenReturnItsTenantWithoutBindingContext() {
        when(clientTenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));

        assertEquals(TEST_TENANT_ID, resolver.resolveClientTenant(TEST_CLIENT_ID));

        verify(clientTenantLookupMock).findTenantIdByClientId(TEST_CLIENT_ID);
    }

    @Test
    void testWhenBoundTenantMatchesClient_thenResolveWithoutChangingContext() {
        when(clientTenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));

        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            assertEquals(TEST_TENANT_ID, resolver.resolveClientTenant(TEST_CLIENT_ID));
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });
    }

    @Test
    void testWhenBoundTenantDiffersFromClient_thenRejectAndKeepOriginalContext() {
        when(clientTenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            var failure = assertThrows(InvalidRequestException.class,
                    () -> resolver.resolveClientTenant(TEST_CLIENT_ID));

            assertEquals(TENANT_MISMATCH_MESSAGE, failure.getMessage());
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenStoredGrantClientMissingOrBlank_thenRejectBeforeLookup(String storedClientId) {
        var failure = assertThrows(InvalidRequestException.class,
                () -> resolver.resolveGrantTenant(TEST_CLIENT_ID, storedClientId, TEST_TENANT_ID));

        assertEquals(STORED_GRANT_REQUIRED_MESSAGE, failure.getMessage());
        verifyNoInteractions(clientTenantLookupMock);
    }

    @Test
    void testWhenStoredGrantTenantMissing_thenRejectBeforeLookup() {
        var failure = assertThrows(InvalidRequestException.class,
                () -> resolver.resolveGrantTenant(TEST_CLIENT_ID, TEST_CLIENT_ID, null));

        assertEquals(STORED_GRANT_REQUIRED_MESSAGE, failure.getMessage());
        verifyNoInteractions(clientTenantLookupMock);
    }

    @Test
    void testWhenGrantBelongsToAnotherClient_thenRejectBeforeLookup() {
        var failure = assertThrows(InvalidRequestException.class,
                () -> resolver.resolveGrantTenant(TEST_CLIENT_ID, OTHER_CLIENT_ID, TEST_TENANT_ID));

        assertEquals(GRANT_CLIENT_MISMATCH_MESSAGE, failure.getMessage());
        verifyNoInteractions(clientTenantLookupMock);
    }

    @Test
    void testWhenRegisteredClientTenantChanged_thenRejectStoredGrant() {
        when(clientTenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(OTHER_TENANT_ID));

        var failure = assertThrows(InvalidRequestException.class,
                () -> resolver.resolveGrantTenant(TEST_CLIENT_ID, TEST_CLIENT_ID, TEST_TENANT_ID));

        assertEquals(GRANT_TENANT_MISMATCH_MESSAGE, failure.getMessage());
    }

    @Test
    void testWhenStoredGrantMatchesRegisteredClientAndTenant_thenResolveGrantTenant() {
        when(clientTenantLookupMock.findTenantIdByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(TEST_TENANT_ID));

        assertEquals(TEST_TENANT_ID, resolver.resolveGrantTenant(TEST_CLIENT_ID, TEST_CLIENT_ID, TEST_TENANT_ID));
    }

    private static Stream<String> blankValues() {
        return Stream.of(null, "", " ", "\t", "\n", "\u2003");
    }
}
