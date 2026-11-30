package janus.identity.user.application.port.usecase;

import java.util.Optional;
import java.util.UUID;

public interface PasswordCredentialUseCase {

    void createPasswordCredential(UUID userId, String rawPassword, boolean mustChangePassword);
    boolean verifyPassword(UUID userId, String rawPassword);
    Optional<UUID> authenticate(String email, String rawPassword);
    void changePassword(UUID userId, String currentPassword, String newPassword);
    void resetPassword(UUID userId, String newPassword);
    void deletePasswordCredential(UUID userId);
}
