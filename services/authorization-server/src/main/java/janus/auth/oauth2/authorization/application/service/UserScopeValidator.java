package janus.auth.oauth2.authorization.application.service;

import janus.auth.oauth2.authorization.application.port.out.UserAuthorityLookup;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.security.authorization.JanusApiScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserScopeValidator {

    private final UserAuthorityLookup userAuthorityLookup;
    private final UserScopePolicy userScopePolicy;

    public Set<String> allowedScopes(UUID tenantId, UUID userId) {
        var authority = userAuthorityLookup.find(tenantId, userId)
                .orElseThrow(() -> new InvalidRequestException("Authorization tenant no longer exists"));
        return userScopePolicy.allowedScopes(authority).stream().map(JanusApiScope::value)
                .collect(Collectors.toUnmodifiableSet());
    }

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
        var allowedScopes = userScopePolicy.allowedScopes(authority);
        return !allowedScopes.containsAll(requestedApiScopes);
    }
}
