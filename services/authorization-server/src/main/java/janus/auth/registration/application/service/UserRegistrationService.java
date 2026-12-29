package janus.auth.registration.application.service;

import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.properties.DashboardLoginProperties;
import janus.auth.registration.application.port.out.UserRegistrar;
import janus.auth.registration.application.port.usecase.UserRegistrationUseCase;
import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserRegistrationService implements UserRegistrationUseCase {

    private final ClientTenantResolver clientTenantResolver;
    private final RegisteredClientRepository clientRepository;
    private final UserRegistrar userRegistrar;
    private final DashboardLoginProperties dashboardLogin;

    @Override
    public UUID register(String clientId, UserRegistrationInput input) {
        if (input == null) {
            throw new InvalidRequestException("User registration details are required");
        }
        if (input.email() == null || input.email().isBlank()) {
            throw new InvalidRequestException("User email must not be null or blank");
        }
        if (input.password() == null || input.password().isBlank()) {
            throw new InvalidRequestException("User password must not be null or blank");
        }
        if (input.userMetadata() == null) {
            throw new InvalidRequestException("User metadata must not be null");
        }

        if (dashboardLogin.clientId().equals(clientId)) {
            throw new ForbiddenException("Dashboard accounts must be registered through organization signup");
        }
        UUID tenantId = clientTenantResolver.resolveClientTenant(clientId);
        return TenantContext.callWithTenant(tenantId, () -> {
            var client = clientRepository.findByClientId(clientId)
                    .orElseThrow(() -> new InvalidRequestException("Invalid client_id"));
            if (!client.isActive()) {
                throw new ForbiddenException("Client is not active");
            }

            return userRegistrar.register(tenantId, input);
        });
    }
}
