package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.PasswordCredentialRepository;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.model.PasswordCredential;
import janus.identity.user.application.port.usecase.model.UserCreateInput;
import janus.identity.user.application.port.usecase.model.UserOutput;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

/**
 * Registers an ordinary user in the tenant context already resolved by the caller.
 * User and password creation succeed or fail together without requiring an admin login.
 */
@Service
@RequiredArgsConstructor
public class UserRegistrationService implements UserRegistrationUseCase {

    private final UserRepository userRepository;
    private final PasswordCredentialRepository passwordCredentialRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper mapper;

    @Override
    @Transactional
    public UserOutput registerUser(UserCreateInput input) {
        validateInput(input);

        var normalizedEmail = input.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResourceAlreadyExistsException("User", "email", normalizedEmail);
        }

        var user = mapper.toUser(input, normalizedEmail);
        var savedUser = userRepository.save(user);
        var credential = PasswordCredential.builder()
                .userId(savedUser.getId())
                .passwordHash(passwordEncoder.encode(input.password()))
                .passwordChangedAt(Instant.now())
                .mustChangePassword(false)
                .build();
        passwordCredentialRepository.create(credential);

        return mapper.toOutput(savedUser);
    }

    private void validateInput(UserCreateInput input) {
        if (input == null) {
            throw new InvalidRequestException("User input must not be null");
        }
        if (input.email() == null || input.email().isBlank()) {
            throw new InvalidRequestException("User email must not be null or blank");
        }
        if (input.password() == null || input.password().isBlank()) {
            throw new InvalidRequestException("User password must not be null or blank");
        }
        if (input.userMetadata() == null) {
            throw new InvalidRequestException("User metadata must not be null");
        }
    }
}
