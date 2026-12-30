package janus.identity.user.adapter.in.web;

import janus.common.TenantContext;
import janus.common.identity.dto.AccountLookupRequest;
import janus.common.identity.dto.AccountResponse;
import janus.common.identity.dto.AccountSearchRequest;
import janus.identity.properties.DashboardAccountProperties;
import janus.identity.user.adapter.in.web.mapper.UserWebMapper;
import janus.identity.user.application.port.usecase.AccountDirectoryUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class InternalAccountDirectoryController {

    public static final String PATH = "/internal/accounts/lookup";
    public static final String SEARCH_PATH = "/internal/accounts/search";

    private final AccountDirectoryUseCase accounts;
    private final DashboardAccountProperties properties;
    private final UserWebMapper mapper;

    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<AccountResponse>> findAccounts(@RequestBody AccountLookupRequest request) {
        var result = TenantContext.callWithTenant(properties.accountTenantId(),
                () -> accounts.findAccounts(request.userIds(), request.query(), request.activeOnly()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(result.stream().map(mapper::toAccountResponse).toList());
    }

    @PostMapping(path = SEARCH_PATH, consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<AccountResponse>> searchAccounts(@RequestBody AccountSearchRequest request) {
        var result = TenantContext.callWithTenant(properties.accountTenantId(),
                () -> accounts.searchAccounts(request.excludedUserIds(), request.query()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(result.stream().map(mapper::toAccountResponse).toList());
    }
}
