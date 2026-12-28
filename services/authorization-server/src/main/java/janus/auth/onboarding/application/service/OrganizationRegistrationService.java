package janus.auth.onboarding.application.service;

import janus.auth.onboarding.application.port.out.OrganizationOnboardingClient;
import janus.auth.onboarding.application.port.out.OrganizationOwnerRegistrar;
import janus.auth.onboarding.application.port.usecase.OrganizationRegistrationUseCase;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationOutput;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class OrganizationRegistrationService implements OrganizationRegistrationUseCase {

    private static final int MAX_DISPLAY_NAME_LENGTH = 255;

    private final OrganizationOnboardingClient onboarding;
    private final OrganizationOwnerRegistrar owners;
    private final DashboardClientRegistrationService dashboardClients;

    @Override
    public OrganizationRegistrationOutput register(OrganizationRegistrationInput input) {
        if (input == null || input.requestId() == null || input.email() == null || input.email().isBlank()
                || input.password() == null || input.password().isBlank()) {
            throw new InvalidRequestException("Signup request ID, email and password are required");
        }
        if (input.displayName() != null && input.displayName().length() > MAX_DISPLAY_NAME_LENGTH) {
            throw new InvalidRequestException("Display name must not exceed " + MAX_DISPLAY_NAME_LENGTH + " characters");
        }
        var reservation = onboarding.begin(input);
        var ownerId = owners.register(reservation.tenantId(), input);
        if (reservation.ownerId() != null && !reservation.ownerId().equals(ownerId)) {
            throw new InvalidServiceResponseException("Onboarding returned a different owner account");
        }
        TenantContext.callWithTenant(reservation.tenantId(), () -> {
            dashboardClients.register(reservation.dashboardClientId());
            return null;
        });
        var completed = onboarding.complete(input.requestId(), ownerId);
        if (!reservation.organizationId().equals(completed.organizationId())
                || !reservation.tenantId().equals(completed.tenantId())
                || !reservation.dashboardClientId().equals(completed.dashboardClientId())
                || !ownerId.equals(completed.ownerId()) || !reservation.issuer().equals(completed.issuer())) {
            throw new InvalidServiceResponseException("Onboarding completion returned inconsistent signup details");
        }
        return new OrganizationRegistrationOutput(completed.organizationId(), completed.tenantId(),
                completed.ownerId(), completed.dashboardClientId().toString(), completed.issuer());
    }
}
