package janus.tenancy.tenant.application.port.out;

import janus.tenancy.tenant.application.port.usecase.model.MemberAccount;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface MemberAccountDirectory {

    Map<UUID, MemberAccount> findAccounts(Set<UUID> userIds);

    List<MemberAccount> searchAccounts(Set<UUID> userIds, String query);
}
