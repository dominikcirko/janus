package janus.identity.user.application.port.out;

import janus.identity.user.application.port.usecase.model.User;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository {

    User save(User user);
    Optional<User> findById(UUID id);
    Optional<User> findByEmail(String email);
    List<User> findAll();
    boolean existsById(UUID id);
    boolean existsByEmail(String email);
    void deleteById(UUID id);
}
