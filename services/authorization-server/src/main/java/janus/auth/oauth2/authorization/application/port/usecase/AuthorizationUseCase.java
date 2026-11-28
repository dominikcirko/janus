package janus.auth.oauth2.authorization.application.port.usecase;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationInput;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationOutput;
import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;

import java.util.Optional;
import java.util.UUID;

public interface AuthorizationUseCase {

    PendingAuthorization authorize(AuthorizationInput input);
    Optional<UUID> verifyUser(PendingAuthorization pendingAuthorization, String email, String password);
    AuthorizationOutput completeAuthorization(UUID attemptId, PendingAuthorization pendingAuthorization,
                                              UUID userId, boolean approved);
}
