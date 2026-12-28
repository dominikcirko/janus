package janus.identity.onboarding.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.identity.onboarding.application.port.out.OrganizationOwnerRegistrationRepository;
import janus.identity.onboarding.application.port.usecase.OrganizationOwnerRegistrationUseCase;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistration;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistrationInput;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.model.UserCreateInput;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class OrganizationOwnerRegistrationService implements OrganizationOwnerRegistrationUseCase {

    private static final int MAX_EMAIL_LENGTH = 320;
    private static final int MAX_DISPLAY_NAME_LENGTH = 255;

    private final OrganizationOwnerRegistrationRepository repository;
    private final UserRegistrationUseCase userRegistration;
    private final UserRepository users;
    private final UserMapper userMapper;
    private final TransactionTemplate transactions;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrganizationOwnerRegistration registerOwner(OrganizationOwnerRegistrationInput input) {
        var normalized = normalize(input);
        try {
            return transactions.execute(_ -> createOrResume(normalized));
        } catch (DataIntegrityViolationException | ResourceAlreadyExistsException conflict) {
            return transactions.execute(_ -> {
                var previous = repository.findById(normalized.requestId()).orElseThrow(() -> conflict);
                requireMatchingRequest(previous, normalized);
                return previous;
            });
        }
    }

    private OrganizationOwnerRegistration createOrResume(OrganizationOwnerRegistrationInput input) {
        var previous = repository.findById(input.requestId());
        if (previous.isPresent()) {
            requireMatchingRequest(previous.get(), input);
            return previous.get();
        }
        var created = userRegistration.registerUser(new UserCreateInput(input.email(), input.password(),
                input.displayName(), null, null, null, Map.of()));
        var owner = users.save(userMapper.toActiveUser(created));
        var registration = new OrganizationOwnerRegistration(input.requestId(), owner.getId(),
                input.email(), input.displayName());
        repository.create(registration);
        return registration;
    }

    private OrganizationOwnerRegistrationInput normalize(OrganizationOwnerRegistrationInput input) {
        if (input == null || input.requestId() == null) {
            throw new InvalidRequestException("Owner registration details and request ID are required");
        }
        if (input.email() == null || input.email().isBlank() || input.email().length() > MAX_EMAIL_LENGTH) {
            throw new InvalidRequestException("Owner email is required and must not exceed " + MAX_EMAIL_LENGTH
                    + " characters");
        }
        if (input.password() == null || input.password().isBlank()) {
            throw new InvalidRequestException("Owner password must not be null or blank");
        }
        if (input.displayName() != null && input.displayName().length() > MAX_DISPLAY_NAME_LENGTH) {
            throw new InvalidRequestException("Owner display name must not exceed " + MAX_DISPLAY_NAME_LENGTH
                    + " characters");
        }
        return new OrganizationOwnerRegistrationInput(input.requestId(),
                input.email().trim().toLowerCase(Locale.ROOT), input.password(),
                input.displayName() == null ? null : input.displayName().strip());
    }

    private void requireMatchingRequest(OrganizationOwnerRegistration previous,
                                        OrganizationOwnerRegistrationInput input) {
        if (!previous.email().equals(input.email()) || !Objects.equals(previous.displayName(), input.displayName())) {
            throw new InvalidRequestException("Idempotency key was already used with different owner details");
        }
    }
}
