package janus.tenancy.tenant.adapter.in.web;

import janus.common.tenancy.dto.TenantRoleResponse;
import janus.common.tenancy.dto.UserAuthorityResponse;
import janus.common.tenancy.dto.TenantAccessResponse;
import janus.tenancy.tenant.adapter.in.web.security.InternalServiceAuthenticator;
import janus.tenancy.tenant.application.port.usecase.TenantMembershipUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.util.List;

@RestController
@RequestMapping(InternalTenantMembershipController.PATH)
@RequiredArgsConstructor
public class InternalTenantMembershipController {

    public static final String PATH = "/internal/tenants";

    private final TenantMembershipUseCase tenantMembershipUseCase;
    private final InternalServiceAuthenticator authenticator;

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<TenantAccessResponse>> getAccessibleTenants(
            @RequestParam UUID userId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (!authenticator.isAuthenticated(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer").build();
        }
        var tenants = tenantMembershipUseCase.getAccessibleTenants(userId).stream()
                .map(tenant -> new TenantAccessResponse(tenant.tenantId(), tenant.organizationId(),
                        tenant.organizationName(), tenant.tenantName(), tenant.environment(), tenant.role()))
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tenants);
    }

    @GetMapping(value = "/{tenantId}/members/{userId}/role", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TenantRoleResponse> getActiveRole(
            @PathVariable UUID tenantId,
            @PathVariable UUID userId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (!authenticator.isAuthenticated(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                    .build();
        }

        return tenantMembershipUseCase.findActiveRole(tenantId, userId)
                .map(role -> ResponseEntity.ok(new TenantRoleResponse(role)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping(value = "/{tenantId}/members/{userId}/authority", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<UserAuthorityResponse> getUserAuthority(
            @PathVariable UUID tenantId,
            @PathVariable UUID userId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (!authenticator.isAuthenticated(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                    .build();
        }

        var authority = tenantMembershipUseCase.getUserAuthority(tenantId, userId);
        return ResponseEntity.ok(new UserAuthorityResponse(
                authority.tenantRole().orElse(null),
                authority.organizationAdministrator(), authority.organizationCreator()));
    }
}
