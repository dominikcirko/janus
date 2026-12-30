package janus.identity.user.application.port.usecase;

import janus.identity.user.application.port.usecase.model.UserOutput;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AccountDirectoryUseCase {

    List<UserOutput> findAccounts(Set<UUID> userIds, String query, boolean activeOnly);

    List<UserOutput> searchAccounts(Set<UUID> excludedUserIds, String query);
}
