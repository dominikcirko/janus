package janus.common.security.token;

import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.UUID;

public interface UserAuthorityResolver {

    Collection<? extends GrantedAuthority> resolve(VerifiedAccessToken verifiedToken, UUID userId);
}
