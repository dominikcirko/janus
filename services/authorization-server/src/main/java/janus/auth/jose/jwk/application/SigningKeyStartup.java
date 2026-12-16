package janus.auth.jose.jwk.application;

import janus.auth.jose.jwk.application.service.SigningKeyManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Requires a complete, readable signing keystore before accepting traffic.
 * Key creation belongs to provisioning; application startup never replaces keys.
 */
@Component
@RequiredArgsConstructor
public class SigningKeyStartup implements InitializingBean {

    private final SigningKeyManager signingKeyManager;

    @Override
    public void afterPropertiesSet() {
        signingKeyManager.validateSigningKeys();
    }
}
