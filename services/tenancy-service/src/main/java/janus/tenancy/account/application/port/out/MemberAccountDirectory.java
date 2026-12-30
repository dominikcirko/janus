package janus.tenancy.account.application.port.out;

import janus.tenancy.account.application.port.usecase.model.MemberAccount;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface MemberAccountDirectory {

    Map<UUID, MemberAccount> findAccounts(Set<UUID> userIds);

    List<MemberAccount> searchAccounts(Set<UUID> userIds, String query);

    List<MemberAccount> searchAccountsExcluding(Set<UUID> excludedUserIds, String query);
}
