package janus.auth.oauth2.authorization.application.port.out;

import janus.common.tenancy.UserAuthority;

import java.util.Optional;
import java.util.UUID;

public interface UserAuthorityLookup {

    Optional<UserAuthority> find(UUID tenantId, UUID userId);
}
