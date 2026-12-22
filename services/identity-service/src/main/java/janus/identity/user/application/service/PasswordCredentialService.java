package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.identity.user.application.port.out.PasswordCredentialRepository;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.model.PasswordCredential;
import janus.identity.user.application.port.usecase.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PasswordCredentialService implements PasswordCredentialUseCase {

    private static final String USER = "User";
    private static final String PASSWORD_CREDENTIAL = "Password credential";
    public static final String PASSWORD_FIELD_LABEL = "Password";
    public static final String NEW_PASSWORD_FIELD_LABEL = "New password";
    public static final String CURRENT_PASSWORD_FIELD_LABEL = "Current password";

    private final PasswordCredentialRepository repository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    @Transactional
    public void createPasswordCredential(UUID userId, String rawPassword, boolean mustChangePassword) {
        if (userId == null) {
            throw new InvalidRequestException("User id must not be null");
        }

        validatePassword(rawPassword, PASSWORD_FIELD_LABEL);
        validateUserExists(userId);

        if (repository.existsByUserId(userId)) {
            throw new ResourceAlreadyExistsException(PASSWORD_CREDENTIAL, "userId", userId);
        }

        var credential = PasswordCredential.builder()
                .userId(userId)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .passwordChangedAt(Instant.now())
                .mustChangePassword(mustChangePassword)
                .build();

        repository.create(credential);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'PASSWORDS_VERIFY') and "
            + "(hasAnyRole('ADMIN', 'OWNER') or #userId.toString() == authentication.name)")
    @Transactional(readOnly = true)
    public boolean verifyPassword(UUID userId, String rawPassword) {
        if (userId == null) {
            throw new InvalidRequestException("User id must not be null");
        }

        validatePassword(rawPassword, PASSWORD_FIELD_LABEL);

        if (userRepository.findById(userId).isEmpty()) {
            return false;
        }

        return passwordMatches(userId, rawPassword);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> authenticate(String email, String rawPassword) {
        if (email == null || email.isBlank()) {
            throw new InvalidRequestException("User email must not be null or blank");
        }
        validatePassword(rawPassword, PASSWORD_FIELD_LABEL);

        return userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .filter(User::isActive)
                .map(User::getId)
                .filter(userId -> passwordMatches(userId, rawPassword));
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'PASSWORDS_CHANGE') and "
            + "#userId.toString() == authentication.name")
    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        if (userId == null) {
            throw new InvalidRequestException("User id must not be null");
        }

        validatePassword(currentPassword, CURRENT_PASSWORD_FIELD_LABEL);
        validatePassword(newPassword, NEW_PASSWORD_FIELD_LABEL);
        validateUserExists(userId);

        var credential = repository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(PASSWORD_CREDENTIAL, "userId", userId));

        if (!passwordEncoder.matches(currentPassword, credential.getPasswordHash())) {
            throw new ForbiddenException(CURRENT_PASSWORD_FIELD_LABEL + " is invalid");
        }

        updatePasswordCredential(userId, newPassword);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'PASSWORDS_RESET') and hasAnyRole('ADMIN', 'OWNER')")
    @Transactional
    public void resetPassword(UUID userId, String newPassword) {
        if (userId == null) {
            throw new InvalidRequestException("User id must not be null");
        }

        validatePassword(newPassword, NEW_PASSWORD_FIELD_LABEL);
        validateUserExists(userId);
        updatePasswordCredential(userId, newPassword);
    }

    @Override
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    @Transactional
    public void deletePasswordCredential(UUID userId) {
        if (userId == null) {
            throw new InvalidRequestException("User id must not be null");
        }

        validateUserExists(userId);
        repository.deleteByUserId(userId);
    }

    private void updatePasswordCredential(UUID userId, String newPassword) {
        var updatedCredential = PasswordCredential.builder()
                .userId(userId)
                .passwordHash(passwordEncoder.encode(newPassword))
                .passwordChangedAt(Instant.now())
                .mustChangePassword(false)
                .build();

        repository.update(updatedCredential);
    }

    private boolean passwordMatches(UUID userId, String rawPassword) {
        return repository.findByUserId(userId)
                .map(credential -> passwordEncoder.matches(rawPassword, credential.getPasswordHash()))
                .orElse(false);
    }

    private void validateUserExists(UUID userId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException(USER, "id", userId);
        }
    }

    private void validatePassword(String password, String labelName) {
        if (password == null || password.isBlank()) {
            throw new InvalidRequestException(labelName + " must not be null or blank");
        }
    }
}
