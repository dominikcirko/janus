package janus.auth.oauth2.authorization.adapter.out.persistence.mapper;

import janus.auth.oauth2.authorization.adapter.out.persistence.entity.AuthorizationCodeEntity;
import janus.common.security.authorization.JanusApiScope;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class AuthorizationCodePersistenceMapperTest {

    private static final String READ_SCOPE = JanusApiScope.USERS_READ.value();
    private static final String CHANGE_PASSWORD_SCOPE = JanusApiScope.PASSWORDS_CHANGE.value();
    private static final List<Arguments> STORED_SCOPES = List.of(
            Arguments.of("", Set.of()),
            Arguments.of(READ_SCOPE, Set.of(READ_SCOPE)),
            Arguments.of(READ_SCOPE + " " + CHANGE_PASSWORD_SCOPE, Set.of(READ_SCOPE, CHANGE_PASSWORD_SCOPE)));
    private static final String REDIRECT_URI = "https://client.example/callback";

    private final AuthorizationCodePersistenceMapper mapper = Mappers.getMapper(AuthorizationCodePersistenceMapper.class);

    @ParameterizedTest
    @FieldSource("STORED_SCOPES")
    void testWhenStoredScopeMapped_thenReturnExpectedScopes(String storedScope, Set<String> expectedScopes) {
        var entity = AuthorizationCodeEntity.builder()
                .redirectUri(REDIRECT_URI)
                .scope(storedScope)
                .build();

        var grant = mapper.toGrant(entity);

        assertEquals(expectedScopes, grant.scopes());
    }
}
