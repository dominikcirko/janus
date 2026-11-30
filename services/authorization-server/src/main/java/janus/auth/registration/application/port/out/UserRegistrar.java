package janus.auth.registration.application.port.out;

import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;

import java.util.UUID;

public interface UserRegistrar {

    UUID register(UUID tenantId, UserRegistrationInput input);
}
