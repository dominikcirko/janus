package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import janus.common.events.factory.RequestContextFactory;
import janus.common.events.factory.SecurityEventFactory;
import janus.common.events.publisher.SecurityEventValidator;
import janus.common.messaging.outbox.OutboxMessage;
import janus.common.messaging.outbox.OutboxRepository;
import janus.common.messaging.outbox.exception.OutboxPersistenceException;
import janus.events.authentication.v1.LoginFailed;
import janus.events.authentication.v1.LoginFailureReason;
import janus.events.v1.ActorType;
import janus.events.v1.EventActor;
import janus.events.v1.EventType;
import janus.events.v1.SecurityEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
final class LoginFailureEvents {

    private static final String STORE_FAILURE_MESSAGE = "Could not store login failure event {} for tenant {}";

    private final SecurityEventFactory eventFactory;
    private final RequestContextFactory requestContextFactory;
    private final OutboxRepository outboxRepository;

    void publish(AuthorizationAttempt attempt, HttpServletRequest request, LoginFailureReason reason) {

        var failureReason = reason == LoginFailureReason.LOGIN_FAILURE_REASON_RATE_LIMITED
                ? "Login blocked: too many attempts"
                : "Login failed: invalid credentials";

        var event = eventFactory.create()
                .setEventType(EventType.EVENT_TYPE_LOGIN_FAILED)
                .setTenantId(attempt.pendingAuthorization().tenantId().toString())
                .setClientId(attempt.pendingAuthorization().clientId())
                .setCorrelationId(attempt.id().toString())
                .setActor(EventActor.newBuilder().setType(ActorType.ACTOR_TYPE_ANONYMOUS))
                .setRequestContext(requestContextFactory.create(request))
                .setLoginFailed(LoginFailed.newBuilder().setReason(reason))
                .setMessage(failureReason)
                .build();

        SecurityEventValidator.validate(event);
        try {
            outboxRepository.saveForPublishing(new OutboxMessage(
                    event.getEventId(), SecurityEvent.getDescriptor().getFullName(), event.toByteArray()));
        } catch (OutboxPersistenceException ex) {
            log.error(STORE_FAILURE_MESSAGE, event.getEventId(), event.getTenantId(), ex);
        }
    }
}
