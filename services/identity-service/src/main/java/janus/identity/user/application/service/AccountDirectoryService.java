package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.AccountDirectoryUseCase;
import janus.identity.user.application.port.usecase.model.UserOutput;
import janus.identity.user.domain.type.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountDirectoryService implements AccountDirectoryUseCase {

    private static final int MAX_QUERY_LENGTH = 320;

    private final UserRepository repository;
    private final UserMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public List<UserOutput> findAccounts(Set<UUID> userIds, String query, boolean activeOnly) {
        if (userIds == null || userIds.stream().anyMatch(java.util.Objects::isNull)) {
            throw new InvalidRequestException("Account IDs are required and must not contain null");
        }
        if (userIds.isEmpty()) {
            return List.of();
        }
        if (query != null) {
            var pattern = searchPattern(query);
            if (pattern == null) {
                return List.of();
            }
            return repository.searchActiveAccounts(userIds, pattern).stream().map(mapper::toOutput).toList();
        }
        return repository.findByIds(userIds).stream()
                .filter(user -> !activeOnly || user.getStatus() == UserStatus.ACTIVE)
                .map(mapper::toOutput).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserOutput> searchAccounts(Set<UUID> excludedUserIds, String query) {
        if (excludedUserIds == null || excludedUserIds.stream().anyMatch(java.util.Objects::isNull)) {
            throw new InvalidRequestException("Excluded account IDs are required and must not contain null");
        }
        var pattern = searchPattern(query);
        if (pattern == null) {
            return List.of();
        }
        return repository.searchActiveAccountsExcluding(excludedUserIds, pattern).stream()
                .map(mapper::toOutput).toList();
    }

    private String searchPattern(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        var normalized = query.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > MAX_QUERY_LENGTH) {
            throw new InvalidRequestException("Account search must not exceed " + MAX_QUERY_LENGTH + " characters");
        }
        return "%" + normalized.replace("!", "!!").replace("%", "!%")
                .replace("_", "!_") + "%";
    }
}
