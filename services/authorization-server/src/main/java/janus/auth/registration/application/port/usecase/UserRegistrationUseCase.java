package janus.auth.registration.application.port.usecase;

import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;

import java.util.UUID;

public interface UserRegistrationUseCase {

    UUID register(String clientId, UserRegistrationInput input);
}
