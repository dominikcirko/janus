package janus.auth.oauth2.authorization.adapter.in.web;

import com.google.protobuf.Timestamp;
import jakarta.servlet.http.HttpServletRequest;
import janus.common.events.publisher.EventPublisher;
import janus.events.authentication.v1.LoginFailed;
import janus.events.authentication.v1.LoginFailureReason;
import janus.events.v1.ActorType;
import janus.events.v1.EventActor;
import janus.events.v1.EventType;
import janus.events.v1.RequestContext;
import janus.events.v1.SecurityEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
final class LoginFailureEvents {

    private static final String SOURCE_SERVICE = "authorization-server";
    private static final int MAX_USER_AGENT_LENGTH = 512;
    private static final String PUBLISH_FAILURE_MESSAGE = "Could not publish login failure event {} for tenant {}";

    private final EventPublisher eventPublisher;
    private final TaskExecutor executor;

    LoginFailureEvents(EventPublisher eventPublisher, @Qualifier("loginEventExecutor") TaskExecutor executor) {
        this.eventPublisher = eventPublisher;
        this.executor = executor;
    }

    void publish(AuthorizationAttempt attempt, HttpServletRequest request, LoginFailureReason reason) {
        var now = Instant.now();
        var requestContext = RequestContext.newBuilder();
        var ipAddress = request.getRemoteAddr();
        if (ipAddress != null && !ipAddress.isBlank()) {
            requestContext.setIpAddress(ipAddress);
        }
        var userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        if (userAgent != null && !userAgent.isBlank()) {
            requestContext.setUserAgent(userAgent.substring(0, Math.min(userAgent.length(), MAX_USER_AGENT_LENGTH)));
        }

        var event = SecurityEvent.newBuilder()
                .setEventId(UUID.randomUUID().toString())
                .setOccurredAt(Timestamp.newBuilder().setSeconds(now.getEpochSecond()).setNanos(now.getNano()))
                .setEventType(EventType.EVENT_TYPE_LOGIN_FAILED)
                .setSourceService(SOURCE_SERVICE)
                .setTenantId(attempt.pendingAuthorization().tenantId().toString())
                .setClientId(attempt.pendingAuthorization().clientId())
                .setCorrelationId(attempt.id().toString())
                .setActor(EventActor.newBuilder().setType(ActorType.ACTOR_TYPE_ANONYMOUS))
                .setRequestContext(requestContext)
                .setLoginFailed(LoginFailed.newBuilder().setReason(reason))
                .setMessage(reason == LoginFailureReason.LOGIN_FAILURE_REASON_RATE_LIMITED
                        ? "Login blocked: too many attempts" : "Login failed: invalid credentials")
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
