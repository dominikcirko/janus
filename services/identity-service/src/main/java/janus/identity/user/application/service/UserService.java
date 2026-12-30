package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.utils.SearchUtils;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.UserUseCase;
import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.application.port.usecase.model.UserCreateInput;
import janus.identity.user.application.port.usecase.model.UserOutput;
import janus.identity.user.application.port.usecase.model.UserUpdateInput;
import janus.identity.user.domain.type.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
public class UserService implements UserUseCase {

    private static final String USER = "User";

    private final UserRepository repository;
    private final PasswordCredentialUseCase passwordCredentialUseCase;
    private final UserRegistrationUseCase userRegistrationUseCase;
    private final UserMapper mapper;

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'USERS_WRITE') and hasAnyRole('ADMIN', 'OWNER')")
    @Transactional
    public UserOutput createUser(UserCreateInput input) {
        return userRegistrationUseCase.registerUser(input);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'USERS_READ') and "
            + "(hasAnyRole('ADMIN', 'OWNER') or #userId.toString() == authentication.name)")
    @Transactional(readOnly = true)
    public UserOutput getUser(UUID userId) {
        return mapper.toOutput(findUser(userId));
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'USERS_READ') and hasAnyRole('ADMIN', 'OWNER')")
    @Transactional(readOnly = true)
    public List<UserOutput> getUsers(String query) {
        var normalized = SearchUtils.normalizeQuery(query);
        return repository.findAll()
                .stream()
                .filter(user -> matchesSearch(user, normalized))
                .map(mapper::toOutput)
                .toList();
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'USERS_WRITE') and "
            + "(hasAnyRole('ADMIN', 'OWNER') or #userId.toString() == authentication.name)")
    @Transactional
    public UserOutput updateUser(UUID userId, UserUpdateInput input) {
        validateUpdateInput(input);

        var user = findUser(userId);
        var updatedUser = mapper.toUpdatedUser(user, input);
        var savedUser = repository.save(updatedUser);

        return mapper.toOutput(savedUser);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'USERS_WRITE') and hasAnyRole('ADMIN', 'OWNER')")
    @Transactional
    public UserOutput changeUserStatus(UUID userId, UserStatus status) {
        if (status == null) {
            throw new InvalidRequestException("User status must not be null");
        }

        var user = findUser(userId);
        var updatedUser = mapper.withUpdatedStatus(user, status);
        var savedUser = repository.save(updatedUser);

        return mapper.toOutput(savedUser);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'USERS_WRITE') and hasAnyRole('ADMIN', 'OWNER')")
    @Transactional
    public void deleteUser(UUID userId) {
        findUser(userId);
        passwordCredentialUseCase.deletePasswordCredential(userId);
        repository.deleteById(userId);
    }

    private User findUser(UUID userId) {
        return repository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(USER, "id", userId));
    }

    private boolean matchesSearch(User user, String query) {
        if (query.isEmpty()) {
            return true;
        }
        var fullName = user.getDisplayName() == null || user.getDisplayName().isBlank()
                ? Stream.of(user.getGivenName(), user.getFamilyName()).filter(Objects::nonNull)
                        .collect(Collectors.joining(" ")).strip()
                : null;
        return SearchUtils.matches(query, user.getEmail(), user.getDisplayName(), user.getGivenName(),
                user.getFamilyName(), fullName);
    }

    private void validateUpdateInput(UserUpdateInput input) {
        if (input == null) {
            throw new InvalidRequestException("User update input must not be null");
        }

        validateUserMetadata(input.userMetadata());
    }

    private void validateUserMetadata(Map<String, Object> userMetadata) {
        if (userMetadata == null) {
            throw new InvalidRequestException("User metadata must not be null");
        }
    }

}
