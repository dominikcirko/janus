package janus.tenancy.tenant.adapter.in.web.security;

import janus.common.security.token.ServiceTokenAuthenticator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class InternalServiceAuthenticator {

    private final ServiceTokenAuthenticator authenticator;

    public InternalServiceAuthenticator(
            @Value("${janus.security.tenant-issuer-service-token}") String serviceToken) {
        this.authenticator = new ServiceTokenAuthenticator(serviceToken);
    }

    // TODO: replace shared-secret authn with mTLS
    public boolean isAuthenticated(String authorization) {
        return authenticator.isAuthenticated(authorization);
    }
}
