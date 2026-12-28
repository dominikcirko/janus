package janus.common.security.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class ServiceTokenAuthenticator {

    private static final String BEARER_PREFIX = "Bearer ";

    private final byte[] serviceToken;

    public ServiceTokenAuthenticator(String serviceToken) {
        this.serviceToken = serviceToken.strip().getBytes(StandardCharsets.UTF_8);
    }

    public boolean isAuthenticated(String authorization) {
        if (serviceToken.length == 0 || authorization == null
                || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return false;
        }
        byte[] presentedToken = authorization.substring(BEARER_PREFIX.length())
                .stripLeading()
                .getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(serviceToken, presentedToken);
    }
}
