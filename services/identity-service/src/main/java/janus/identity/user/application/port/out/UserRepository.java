package janus.identity.user.application.port.out;

import janus.identity.user.application.port.usecase.model.User;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface UserRepository {

    User save(User user);
    Optional<User> findById(UUID id);
    Optional<User> findByEmail(String email);
    List<User> findAll();
    List<User> findByIds(Set<UUID> userIds);
    List<User> searchActiveAccounts(Set<UUID> userIds, String pattern);
    List<User> searchActiveAccountsExcluding(Set<UUID> excludedUserIds, String pattern);
    boolean existsById(UUID id);
    boolean existsByEmail(String email);
    void deleteById(UUID id);
}
