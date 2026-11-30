package janus.auth.registration.application.port.usecase.model;

import java.util.Map;

public record UserRegistrationInput(
        String email,
        String password,
        String displayName,
        String givenName,
        String familyName,
        String pictureUri,
        Map<String, Object> userMetadata
) {
}
