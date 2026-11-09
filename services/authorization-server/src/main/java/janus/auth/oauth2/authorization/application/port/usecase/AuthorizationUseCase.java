package janus.auth.oauth2.authorization.application.port.usecase;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationInput;
import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;

public interface AuthorizationUseCase {

    PendingAuthorization authorize(AuthorizationInput input);
}
