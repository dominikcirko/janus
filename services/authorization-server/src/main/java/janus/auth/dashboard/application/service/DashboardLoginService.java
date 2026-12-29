package janus.auth.dashboard.application.service;

import janus.auth.dashboard.application.port.usecase.model.DashboardLogin;
import janus.auth.dashboard.application.port.usecase.DashboardLoginUseCase;
import janus.auth.oauth2.client.application.port.out.ClientTenantLookup;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;
import janus.auth.oauth2.token.application.port.out.TenantIssuerLookup;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.auth.properties.DashboardLoginProperties;
import janus.auth.properties.OrganizationOnboardingProperties;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DashboardLoginService implements DashboardLoginUseCase {

    public static final String ACCESS_SCOPE = "dashboard:access";

    private final DashboardLoginProperties properties;
    private final OrganizationOnboardingProperties onboardingProperties;
    private final ClientTenantLookup tenantLookup;
    private final RegisteredClientRepository clients;
    private final TenantIssuerLookup issuers;

    @Override
    public DashboardLogin getLogin() {
        String clientId = properties.clientId();
        var tenantId = tenantLookup.findTenantIdByClientId(clientId)
                .orElseThrow(() -> new InvalidConfigurationException("Dashboard OAuth client is not registered"));
        TenantContext.callWithTenant(tenantId, () -> {
            var client = clients.findByClientId(clientId)
                    .orElseThrow(() -> new InvalidConfigurationException("Dashboard OAuth client is not registered"));
            if (!client.isActive() || client.getType() != ClientType.PUBLIC
                    || client.getAuthenticationMethod() != ClientAuthenticationMethod.NONE
                    || client.getClientSecretHash() != null
                    || !client.getGrantTypes().contains(GrantType.AUTHORIZATION_CODE)
                    || !client.getGrantTypes().contains(GrantType.REFRESH_TOKEN)
                    || !client.supportsResponseType(ResponseType.CODE)
                    || !client.hasRedirectUri(onboardingProperties.dashboardRedirectUri().toString())
                    || !client.getScopes().contains(ACCESS_SCOPE)) {
                throw new InvalidConfigurationException("Dashboard OAuth client has invalid login settings");
            }
            return null;
        });
        try {
            return new DashboardLogin(tenantId, clientId, issuers.getIssuer(tenantId));
        } catch (TokenException _) {
            throw new InvalidConfigurationException("Dashboard login tenant does not exist");
        }
    }
}
