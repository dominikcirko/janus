package janus.auth.oauth2.authorization.application.service;

import janus.auth.oauth2.authorization.application.port.out.UserAuthorityLookup;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.security.authorization.JanusApiScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserScopeValidator {

    private final UserAuthorityLookup userAuthorityLookup;
    private final UserScopePolicy userScopePolicy;

    public boolean exceedsAllowedScopes(UUID tenantId, UUID userId, Set<String> requestedScopes) {
        var requestedApiScopes = EnumSet.noneOf(JanusApiScope.class);
        for (var scope : JanusApiScope.values()) {
            if (requestedScopes.contains(scope.value())) {
                requestedApiScopes.add(scope);
            }
        }
        if (requestedApiScopes.isEmpty()) {
            return false;
        }

        var authority = userAuthorityLookup.find(tenantId, userId)
                .orElseThrow(() -> new InvalidRequestException("Authorization tenant no longer exists"));
        var allowedScopes = userScopePolicy.allowedScopes(
                authority.tenantRole(), authority.organizationAdministrator());
        return !allowedScopes.containsAll(requestedApiScopes);
    }
}
