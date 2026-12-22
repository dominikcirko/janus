package janus.auth.jose.jwk.application.port.usecase;

import janus.auth.jose.jwk.domain.model.JWKSet;

import java.security.cert.X509Certificate;

public interface JwksUseCase {

    JWKSet getPublicJwkSet();

    X509Certificate getCertificate(String kid);
}
