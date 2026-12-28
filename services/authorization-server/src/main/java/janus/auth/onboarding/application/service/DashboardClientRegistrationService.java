package janus.auth.onboarding.application.service;

import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;
import janus.auth.properties.OrganizationOnboardingProperties;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.security.authorization.JanusApiScope;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardClientRegistrationService {

    private static final String CLIENT_NAME = "Janus Admin Dashboard";
    private static final Set<GrantType> GRANT_TYPES = Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN);
    private static final Set<ResponseType> RESPONSE_TYPES = Set.of(ResponseType.CODE);
    private static final Set<String> SCOPES = Arrays.stream(JanusApiScope.values())
            .filter(scope -> scope != JanusApiScope.ORGANIZATIONS_CREATE)
            .map(JanusApiScope::value)
            .collect(Collectors.toUnmodifiableSet());

    private final RegisteredClientRepository repository;
    private final OrganizationOnboardingProperties properties;
    private final TransactionTemplate transactions;

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void register(UUID reservedClientId) {
        String clientId = reservedClientId.toString();
        try {
            transactions.executeWithoutResult(_ -> {
                var previous = repository.findByClientId(clientId);
                if (previous.isPresent()) {
                    requireMatchingClient(previous.get());
                    return;
                }
                repository.save(RegisteredClient.builder()
                        .clientId(clientId)
                        .clientName(CLIENT_NAME)
                        .type(ClientType.PUBLIC)
                        .authenticationMethod(ClientAuthenticationMethod.NONE)
                        .status(ClientStatus.ACTIVE)
                        .redirectUris(Set.of(properties.dashboardRedirectUri().toString()))
                        .grantTypes(GRANT_TYPES)
                        .responseTypes(RESPONSE_TYPES)
                        .scopes(SCOPES)
                        .build());
            });
        } catch (DataIntegrityViolationException conflict) {
            transactions.executeWithoutResult(_ ->
                    requireMatchingClient(repository.findByClientId(clientId).orElseThrow(() -> conflict)));
        }
    }

    private void requireMatchingClient(RegisteredClient client) {
        if (!client.isActive() || client.getType() != ClientType.PUBLIC
                || client.getAuthenticationMethod() != ClientAuthenticationMethod.NONE
                || !client.getRedirectUris().equals(Set.of(properties.dashboardRedirectUri().toString()))
                || !client.getGrantTypes().equals(GRANT_TYPES) || !client.getResponseTypes().equals(RESPONSE_TYPES)
                || !client.getScopes().equals(SCOPES) || client.getClientSecretHash() != null) {
            throw new InvalidRequestException("Reserved dashboard client has different registration settings");
        }
    }
}
