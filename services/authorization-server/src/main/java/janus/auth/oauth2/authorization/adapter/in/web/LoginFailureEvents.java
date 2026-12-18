package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import janus.common.events.factory.RequestContextFactory;
import janus.common.events.factory.SecurityEventFactory;
import janus.common.events.publisher.EventPublisher;
import janus.events.authentication.v1.LoginFailed;
import janus.events.authentication.v1.LoginFailureReason;
import janus.events.v1.ActorType;
import janus.events.v1.EventActor;
import janus.events.v1.EventType;
import janus.events.v1.SecurityEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

@Slf4j
@Component
final class LoginFailureEvents {

    private static final String PUBLISH_FAILURE_MESSAGE = "Could not publish login failure event {} for tenant {}";

    private final SecurityEventFactory eventFactory;
    private final RequestContextFactory requestContextFactory;
    private final EventPublisher eventPublisher;
    private final TaskExecutor executor;

    LoginFailureEvents(SecurityEventFactory eventFactory, RequestContextFactory requestContextFactory,
                       EventPublisher eventPublisher, @Qualifier("loginEventExecutor") TaskExecutor executor) {
        this.eventFactory = eventFactory;
        this.requestContextFactory = requestContextFactory;
        this.eventPublisher = eventPublisher;
        this.executor = executor;
    }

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

        try {
            executor.execute(() -> send(event));
        } catch (RuntimeException ex) {
            log.error(PUBLISH_FAILURE_MESSAGE, event.getEventId(), event.getTenantId(), ex);
        }
    }

    private void send(SecurityEvent event) {
        try {
            eventPublisher.publish(event).whenComplete((_, failure) -> {
                if (failure != null) {
                    log.error(PUBLISH_FAILURE_MESSAGE, event.getEventId(), event.getTenantId(), failure);
                }
            });
        } catch (RuntimeException ex) {
            log.error(PUBLISH_FAILURE_MESSAGE, event.getEventId(), event.getTenantId(), ex);
        }
    }
}
