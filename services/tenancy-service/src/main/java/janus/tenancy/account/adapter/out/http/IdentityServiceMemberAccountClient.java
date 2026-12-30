package janus.tenancy.account.adapter.out.http;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ServiceUnavailableException;
import janus.common.identity.dto.AccountLookupRequest;
import janus.common.identity.dto.AccountResponse;
import janus.common.identity.dto.AccountSearchRequest;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.UnknownContentTypeException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

@RequiredArgsConstructor
public final class IdentityServiceMemberAccountClient implements MemberAccountDirectory {

    private static final String PATH = "/internal/accounts/lookup";
    private static final String SEARCH_PATH = "/internal/accounts/search";
    private static final int MAX_SEARCH_RESULTS = 20;

    private final RestClient restClient;

    @Override
    public Map<UUID, MemberAccount> findAccounts(Set<UUID> userIds) {
        return lookup(userIds, null, false);
    }

    @Override
    public List<MemberAccount> searchAccounts(Set<UUID> userIds, String query) {
        var accounts = lookup(userIds, query, true);
        return searchResults(accounts);
    }

    @Override
    public List<MemberAccount> searchAccountsExcluding(Set<UUID> excludedUserIds, String query) {
        var accounts = requestAccounts(SEARCH_PATH, new AccountSearchRequest(excludedUserIds, query),
                userId -> !excludedUserIds.contains(userId), true);
        return searchResults(accounts);
    }

    private List<MemberAccount> searchResults(Map<UUID, MemberAccount> accounts) {
        if (accounts.size() > MAX_SEARCH_RESULTS) {
            throw new InvalidServiceResponseException("Identity service returned too many account search results");
        }
        return new ArrayList<>(accounts.values());
    }

    private Map<UUID, MemberAccount> lookup(Set<UUID> userIds, String query, boolean activeOnly) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return requestAccounts(PATH, new AccountLookupRequest(userIds, query, activeOnly), userIds::contains, activeOnly);
    }

    private Map<UUID, MemberAccount> requestAccounts(String path, Object request, Predicate<UUID> acceptsUserId,
            boolean activeOnly) {
        try {
            var response = restClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toEntity(AccountResponse[].class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || body == null) {
                throw new InvalidServiceResponseException("Identity service did not return account details");
            }
            var accounts = new LinkedHashMap<UUID, MemberAccount>();
            for (var account : body) {
                if (account == null || account.userId() == null || !acceptsUserId.test(account.userId())
                        || account.email() == null || account.email().isBlank()
                        || (activeOnly && !account.active()) || accounts.containsKey(account.userId())) {
                    throw new InvalidServiceResponseException("Identity service returned invalid account details");
                }
                accounts.put(account.userId(), new MemberAccount(account.userId(), account.displayName(),
                        account.email(), account.pictureUri(), account.active()));
            }
            return accounts;
        } catch (RestClientException ex) {
            if (ex instanceof UnknownContentTypeException
                    || (ex.contains(HttpMessageNotReadableException.class) && !ex.contains(IOException.class))) {
                throw new InvalidServiceResponseException("Identity service returned unreadable account details");
            }
            throw new ServiceUnavailableException("Identity service is unavailable; member accounts could not be loaded");
        }
    }
}
