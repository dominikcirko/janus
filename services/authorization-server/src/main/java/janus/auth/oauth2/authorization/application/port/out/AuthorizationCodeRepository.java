package janus.auth.oauth2.authorization.application.port.out;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;

public interface AuthorizationCodeRepository {

    void save(AuthorizationCodeGrant grant);
}
