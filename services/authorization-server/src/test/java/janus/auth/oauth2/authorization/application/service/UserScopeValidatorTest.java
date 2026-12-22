package janus.auth.oauth2.authorization.application.service;

import janus.auth.oauth2.authorization.application.port.out.UserAuthorityLookup;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.authorization.JanusApiScope;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.UserAuthority;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class UserScopeValidatorTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String EXTERNAL_SCOPE = "calendar:read";
    private static final String OTHER_EXTERNAL_SCOPE = "calendar:write";
    private static final String MISSING_TENANT_MESSAGE = "Authorization tenant no longer exists";
    private static final int EXPECTED_AUTHORITY_LOOKUPS = 2;

    @Mock
    private UserAuthorityLookup authorityLookupMock;

    private UserScopeValidator validator;

    @BeforeEach
    void setUp() {
        validator = new UserScopeValidator(authorityLookupMock, new UserScopePolicy());
    }

    @ParameterizedTest
    @MethodSource("externalScopeRequests")
    void testWhenNoJanusApiScopesRequested_thenAllowWithoutAuthorityLookup(Set<String> scopes) {
        assertFalse(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, scopes));

        verifyNoInteractions(authorityLookupMock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testWhenOnlyOrdinaryUserScopesRequested_thenAllowWithOrWithoutTenantMembership(boolean member) {
        var role = member ? Optional.of(TenantRole.MEMBER) : Optional.<TenantRole>empty();
        var authority = new UserAuthority(role, false, false);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.of(authority));
        var scopes = Set.of(JanusApiScope.USERS_READ.value(), JanusApiScope.USERS_WRITE.value(),
                JanusApiScope.PASSWORDS_CHANGE.value(), JanusApiScope.PASSWORDS_VERIFY.value(), EXTERNAL_SCOPE);

        assertFalse(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, scopes));

        verify(authorityLookupMock).find(TEST_TENANT_ID, TEST_USER_ID);
    }

    @ParameterizedTest
    @EnumSource(value = JanusApiScope.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"USERS_READ", "USERS_WRITE", "PASSWORDS_CHANGE", "PASSWORDS_VERIFY"})
    void testWhenRequestIncludesUnauthorizedApiScope_thenRejectWholeRequest(JanusApiScope forbiddenScope) {
        var authority = new UserAuthority(Optional.of(TenantRole.MEMBER), false, false);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.of(authority));
        var scopes = Set.of(JanusApiScope.USERS_READ.value(), forbiddenScope.value(), EXTERNAL_SCOPE);

        assertTrue(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, scopes));
    }

    @Test
    void testWhenUserHasAllAuthorities_thenAllowAllApiScopesAlongsideExternalScopes() {
        var authority = new UserAuthority(Optional.of(TenantRole.OWNER), true, true);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.of(authority));
        var scopes = Arrays.stream(JanusApiScope.values()).map(JanusApiScope::value)
                .collect(Collectors.toCollection(HashSet::new));
        scopes.add(EXTERNAL_SCOPE);

        assertFalse(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, scopes));
    }

    @Test
    void testWhenOrganizationCreationApprovedWithoutMembership_thenAllowOrganizationCreationScope() {
        var authority = new UserAuthority(Optional.empty(), false, true);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.of(authority));

        assertFalse(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID,
                Set.of(JanusApiScope.ORGANIZATIONS_CREATE.value())));
    }

    @Test
    void testWhenOrganizationAdminRequestsTenantPasswordReset_thenRejectRequest() {
        var authority = new UserAuthority(Optional.empty(), true, false);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.of(authority));

        assertTrue(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID,
                Set.of(JanusApiScope.ORGANIZATIONS_WRITE.value(), JanusApiScope.PASSWORDS_RESET.value())));
    }

    @Test
    void testWhenTenantNoLongerExists_thenRejectApiScopeValidation() {
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.empty());

        var scopes = Set.of(JanusApiScope.USERS_READ.value());
        var failure = assertThrows(InvalidRequestException.class, () -> validator.exceedsAllowedScopes(
                TEST_TENANT_ID, TEST_USER_ID, scopes));

        assertEquals(MISSING_TENANT_MESSAGE, failure.getMessage());
    }

    @Test
    void testWhenAuthorityLookupFails_thenPropagateFailureInsteadOfAllowingScopes() {
        var failure = new InvalidServiceResponseException("Tenancy service is unavailable");
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenThrow(failure);

        var scopes = Set.of(JanusApiScope.USERS_READ.value());
        var result = assertThrows(InvalidServiceResponseException.class, () -> validator.exceedsAllowedScopes(
                TEST_TENANT_ID, TEST_USER_ID, scopes));

        assertSame(failure, result);
    }

    @Test
    void testWhenAdminRoleRevoked_thenRejectPreviouslyAllowedScopeOnNextCheck() {
        var administrator = new UserAuthority(Optional.of(TenantRole.ADMIN), false, false);
        var member = new UserAuthority(Optional.of(TenantRole.MEMBER), false, false);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID))
                .thenReturn(Optional.of(administrator), Optional.of(member));
        var scopes = Set.of(JanusApiScope.PASSWORDS_RESET.value());

        assertFalse(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, scopes));
        assertTrue(validator.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, scopes));

        verify(authorityLookupMock, times(EXPECTED_AUTHORITY_LOOKUPS)).find(TEST_TENANT_ID, TEST_USER_ID);
    }

    private static Stream<Set<String>> externalScopeRequests() {
        return Stream.of(Set.of(), Set.of(EXTERNAL_SCOPE), Set.of(EXTERNAL_SCOPE, OTHER_EXTERNAL_SCOPE));
    }
}
