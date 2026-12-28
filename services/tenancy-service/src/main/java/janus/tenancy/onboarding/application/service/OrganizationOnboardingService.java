package janus.tenancy.onboarding.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.tenancy.TenantRole;
import janus.tenancy.onboarding.application.port.out.OrganizationOnboardingRepository;
import janus.tenancy.onboarding.application.port.usecase.OrganizationOnboardingUseCase;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboardingInput;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.out.OrganizationRepository;
import janus.tenancy.organization.application.port.usecase.model.Organization;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.out.TenantRepository;
import janus.tenancy.tenant.application.port.usecase.model.Tenant;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class OrganizationOnboardingService implements OrganizationOnboardingUseCase {
    private static final String ONBOARDING = "Organization onboarding";
    private static final int MAX_TEXT_LENGTH = 255;
    // Allow lowercase letters and digits, with single hyphens separating groups.
    // Accepts "acme", "acme-company" and "team-42".
    // Rejects spaces and leading, trailing or consecutive hyphens, such as "-acme", "acme-" and "acme--company".
    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

    private final OrganizationOnboardingRepository repository;
    private final OrganizationRepository organizations;
    private final TenantRepository tenants;
    private final OrganizationMembershipRepository organizationMemberships;
    private final TenantMembershipRepository tenantMemberships;
    private final TransactionTemplate transactions;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrganizationOnboarding begin(OrganizationOnboardingInput input) {
        var normalized = normalize(input);
        try {
            return transactions.execute(_ -> createOrResume(normalized));
        } catch (DataIntegrityViolationException | ResourceAlreadyExistsException conflict) {
            return transactions.execute(_ -> {
                var previous = repository.findByIdForUpdate(normalized.requestId()).orElseThrow(() -> conflict);
                requireMatchingRequest(previous, normalized);
                return previous;
            });
        }
    }

    private OrganizationOnboarding createOrResume(OrganizationOnboardingInput normalized) {
        var previous = repository.findByIdForUpdate(normalized.requestId());
        if (previous.isPresent()) {
            requireMatchingRequest(previous.get(), normalized);
            return previous.get();
        }
        if (organizations.existsBySlug(normalized.organizationSlug())) {
            throw new ResourceAlreadyExistsException("Organization", "slug", normalized.organizationSlug());
        }
        var organization = organizations.save(Organization.builder()
                .name(normalized.organizationName()).slug(normalized.organizationSlug())
                .status(OrganizationStatus.SUSPENDED).build());
        String issuer = createTenantIssuer(normalized.issuerBaseUrl());
        var tenant = tenants.save(Tenant.builder().organizationId(organization.getId())
                .name(normalized.tenantName()).slug(normalized.tenantSlug()).environment(normalized.environment())
                .status(TenantStatus.SUSPENDED).issuer(issuer).build());
        return repository.save(OrganizationOnboarding.builder().id(normalized.requestId())
                .organizationId(organization.getId()).tenantId(tenant.getId()).consoleClientId(UUID.randomUUID())
                .organizationName(normalized.organizationName()).organizationSlug(normalized.organizationSlug())
                .tenantName(normalized.tenantName()).tenantSlug(normalized.tenantSlug())
                .environment(normalized.environment()).ownerEmail(normalized.ownerEmail())
                .issuer(tenant.getIssuer()).build());
    }

    @Override
    @Transactional
    public OrganizationOnboarding complete(UUID requestId, UUID ownerId) {
        if (requestId == null || ownerId == null) {
            throw new InvalidRequestException("Onboarding request and owner IDs are required");
        }
        var onboarding = repository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException(ONBOARDING, "id", requestId));
        if (onboarding.ownerId() != null) {
            if (!onboarding.ownerId().equals(ownerId)) {
                throw new ForbiddenException("Onboarding already belongs to another owner");
            }
            return onboarding;
        }
        var organization = organizations.findById(onboarding.organizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization", "id", onboarding.organizationId()));
        var tenant = tenants.findById(onboarding.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", "id", onboarding.tenantId()));
        organizationMemberships.save(OrganizationMembership.builder().organizationId(organization.getId())
                .userId(ownerId).role(OrganizationRole.OWNER).build());
        tenantMemberships.save(TenantMembership.builder().tenantId(tenant.getId()).userId(ownerId)
                .role(TenantRole.OWNER).status(TenantMembershipStatus.ACTIVE).metadata(Map.of()).build());
        organizations.save(Organization.builder().id(organization.getId()).name(organization.getName())
                .slug(organization.getSlug()).status(OrganizationStatus.ACTIVE).build());
        tenants.save(Tenant.builder().id(tenant.getId()).organizationId(organization.getId())
                .name(tenant.getName()).slug(tenant.getSlug()).environment(tenant.getEnvironment())
                .issuer(tenant.getIssuer()).status(TenantStatus.ACTIVE).build());
        return repository.save(onboarding.toBuilder().ownerId(ownerId).build());
    }

    private String createTenantIssuer(URI baseUrl) {
        String issuerId = UUID.randomUUID().toString();
        return UriComponentsBuilder.fromUri(baseUrl)
                .pathSegment("tenants", issuerId)
                .build()
                .toUriString();
    }

    private OrganizationOnboardingInput normalize(OrganizationOnboardingInput input) {
        if (input == null || input.requestId() == null || input.environment() == null) {
            throw new InvalidRequestException("Onboarding details, request ID and environment are required");
        }
        validateIssuer(input);
        return new OrganizationOnboardingInput(input.requestId(), text(input.organizationName(), "Organization name"),
                slug(input.organizationSlug()), text(input.tenantName(), "Tenant name"), slug(input.tenantSlug()),
                input.environment(), text(input.ownerEmail(), "Owner email").toLowerCase(Locale.ROOT), input.issuerBaseUrl());
    }

    private void validateIssuer(OrganizationOnboardingInput input) {
        var uri = input.issuerBaseUrl();
        if (uri == null || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
            throw new InvalidRequestException("Issuer base URL must be an absolute HTTP or HTTPS URL");
        }
    }

    private String text(String value, String label) {
        if (value == null || value.isBlank() || value.length() > MAX_TEXT_LENGTH) {
            throw new InvalidRequestException(label + " is required and must not exceed " + MAX_TEXT_LENGTH + " characters");
        }
        return value.strip();
    }

    private String slug(String value) {
        String normalized = text(value, "Slug").toLowerCase(Locale.ROOT);
        if (!SLUG.matcher(normalized).matches()) {
            throw new InvalidRequestException("Slug must contain lowercase letters, digits and single hyphens");
        }
        return normalized;
    }

    private void requireMatchingRequest(OrganizationOnboarding previous, OrganizationOnboardingInput input) {
        if (!previous.organizationName().equals(input.organizationName())
                || !previous.organizationSlug().equals(input.organizationSlug())
                || !previous.tenantName().equals(input.tenantName())
                || !previous.tenantSlug().equals(input.tenantSlug())
                || previous.environment() != input.environment()
                || !previous.ownerEmail().equals(input.ownerEmail())) {
            throw new InvalidRequestException("Idempotency key was already used with different organization details");
        }
    }
}
