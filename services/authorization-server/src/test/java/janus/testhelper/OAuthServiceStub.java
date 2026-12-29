package janus.testhelper;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import janus.auth.oauth2.authorization.adapter.out.http.dto.CredentialRequest;
import janus.auth.oauth2.authorization.adapter.out.http.dto.CredentialResponse;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOnboardingCompletionRequest;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOnboardingRequest;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOnboardingResponse;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOwnerRegistrationRequest;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOwnerRegistrationResponse;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.dto.TenantRoleResponse;
import janus.common.tenancy.dto.TenantAccessResponse;
import janus.common.tenancy.dto.UserAuthorityResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public final class OAuthServiceStub implements AutoCloseable {

    public static final String SERVICE_TOKEN = "oauth-flow-service-token";
    public static final String ONBOARDING_SERVICE_TOKEN = "oauth-test-onboarding-token";
    public static final String JWKS_PATH = "/oauth2/jwks";
    private static final String LOOPBACK_ADDRESS = "127.0.0.1";
    private static final String ROOT_PATH = "/";
    private static final String AUTHENTICATION_PATH = "/internal/identity/authenticate";
    private static final String TENANTS_PATH = "/internal/tenants";
    private static final String TENANT_PATH = TENANTS_PATH + "/";
    private static final String ENVIRONMENT = "DEVELOPMENT";
    private static final String MEMBERS_PATH = "/members/";
    private static final String AUTHORITY_SUFFIX = "/authority";
    private static final String ROLE_SUFFIX = "/role";
    private static final String ISSUER_SUFFIX = "/issuer";
    private static final String ISSUER_KEY = "issuer";
    private static final String ONBOARDING_PATH = "/internal/organizations/onboarding";
    private static final String OWNER_REGISTRATION_PATH = "/internal/identity/owners/register";
    private static final String COMPLETE_SUFFIX = "/complete";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final int EPHEMERAL_PORT = 0;
    private static final int DEFAULT_BACKLOG = 0;
    private static final int STOP_DELAY_SECONDS = 0;
    private static final int NO_REQUESTS = 0;
    private static final long NO_RESPONSE_BODY = -1L;

    private final ConcurrentMap<UUID, TenantAccessResponse> accessibleTenants = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, String> tenantIssuers = new ConcurrentHashMap<>();
    private volatile boolean membershipsUnavailable;
    private final HttpServer server;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicInteger credentialRequests = new AtomicInteger(NO_REQUESTS);
    private final AtomicInteger beginRequests = new AtomicInteger(NO_REQUESTS);
    private final AtomicInteger ownerRequests = new AtomicInteger(NO_REQUESTS);
    private final AtomicInteger completionRequests = new AtomicInteger(NO_REQUESTS);
    private volatile UUID tenantId;
    private volatile UUID userId;
    private volatile String email;
    private volatile String password;
    private volatile String issuer;
    private volatile String publishedJwks;
    private volatile UUID onboardingRequestId;
    private volatile UUID organizationId;
    private volatile UUID dashboardClientId;
    private volatile boolean reserved;
    private volatile boolean ownerCreated;
    private volatile boolean completed;
    private volatile SignupFailure failure;
    private volatile String corruptCompletionField;
    private volatile boolean corruptOwnerResponse;

    public OAuthServiceStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress(LOOPBACK_ADDRESS, EPHEMERAL_PORT), DEFAULT_BACKLOG);
        server.createContext(ROOT_PATH, this::handle);
        server.start();
    }

    public String baseUrl() {
        return "http://" + LOOPBACK_ADDRESS + ":" + server.getAddress().getPort();
    }

    public void configure(UUID tenantId, UUID userId, String email, String password, String issuer) {
        accessibleTenants.clear();
        tenantIssuers.clear();
        membershipsUnavailable = false;
        this.tenantId = tenantId;
        this.userId = userId;
        this.email = email;
        this.password = password;
        this.issuer = issuer;
        publishedJwks = null;
        credentialRequests.set(NO_REQUESTS);
        onboardingRequestId = null;
        organizationId = null;
        dashboardClientId = null;
        reserved = false;
        ownerCreated = true;
        completed = false;
        failure = null;
        corruptCompletionField = null;
        corruptOwnerResponse = false;
        beginRequests.set(NO_REQUESTS);
        ownerRequests.set(NO_REQUESTS);
        completionRequests.set(NO_REQUESTS);
    }

    public void enableOnboarding(UUID requestId, UUID organizationId, UUID dashboardClientId) {
        this.onboardingRequestId = requestId;
        this.organizationId = organizationId;
        this.dashboardClientId = dashboardClientId;
        ownerCreated = false;
    }

    public void grantTenantAccess(UUID tenantId, UUID organizationId, String issuer, TenantRole role) {
        tenantIssuers.put(tenantId, issuer);
        accessibleTenants.put(tenantId, new TenantAccessResponse(tenantId, organizationId,
                "Organization " + organizationId, "Tenant " + tenantId, ENVIRONMENT, role));
    }

    public void revokeTenantAccess(UUID tenantId) {
        accessibleTenants.remove(tenantId);
    }

    public void setMembershipsUnavailable(boolean unavailable) {
        membershipsUnavailable = unavailable;
    }

    public void failNext(SignupFailure failure) {
        this.failure = failure;
    }

    public void corruptNextCompletion(String field) {
        corruptCompletionField = field;
    }

    public void corruptNextOwnerResponse() {
        corruptOwnerResponse = true;
    }

    public int beginRequestCount() {
        return beginRequests.get();
    }

    public int ownerRequestCount() {
        return ownerRequests.get();
    }

    public int completionRequestCount() {
        return completionRequests.get();
    }

    public void publishJwks(String json) {
        publishedJwks = json;
    }

    public int credentialRequestCount() {
        return credentialRequests.get();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            var path = exchange.getRequestURI().getPath();
            if (JWKS_PATH.equals(path) && publishedJwks != null) {
                reply(exchange, HttpStatus.OK, publishedJwks.getBytes(StandardCharsets.UTF_8));
                return;
            }
            if (ONBOARDING_PATH.equals(path) || OWNER_REGISTRATION_PATH.equals(path)
                    || (onboardingRequestId != null && (ONBOARDING_PATH + "/" + onboardingRequestId + COMPLETE_SUFFIX).equals(path))) {
                handleOnboarding(exchange, path);
                return;
            }
            if (!(BEARER_PREFIX + SERVICE_TOKEN).equals(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION))) {
                reply(exchange, HttpStatus.UNAUTHORIZED, null);
                return;
            }
            if (tenantId == null) {
                reply(exchange, HttpStatus.SERVICE_UNAVAILABLE, null);
                return;
            }
            if (TENANTS_PATH.equals(path)) {
                if (membershipsUnavailable) {
                    reply(exchange, HttpStatus.SERVICE_UNAVAILABLE, null);
                } else if (("userId=" + userId).equals(exchange.getRequestURI().getQuery())) {
                    reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(List.copyOf(accessibleTenants.values())));
                } else {
                    reply(exchange, HttpStatus.FORBIDDEN, null);
                }
                return;
            }
            for (var entry : tenantIssuers.entrySet()) {
                var targetPath = TENANT_PATH + entry.getKey();
                var memberPath = targetPath + MEMBERS_PATH + userId;
                if ((targetPath + ISSUER_SUFFIX).equals(path)) {
                    reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(Map.of(ISSUER_KEY, entry.getValue())));
                    return;
                }
                var membership = accessibleTenants.get(entry.getKey());
                if ((memberPath + ROLE_SUFFIX).equals(path)) {
                    reply(exchange, membership == null ? HttpStatus.NOT_FOUND : HttpStatus.OK,
                            membership == null ? null : objectMapper.writeValueAsBytes(new TenantRoleResponse(membership.role())));
                    return;
                }
                if ((memberPath + AUTHORITY_SUFFIX).equals(path)) {
                    reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(new UserAuthorityResponse(
                            membership == null ? null : membership.role(), completed && tenantId.equals(entry.getKey()), false)));
                    return;
                }
            }
            if (AUTHENTICATION_PATH.equals(path)) {
                credentialRequests.incrementAndGet();
                var request = objectMapper.readValue(exchange.getRequestBody(), CredentialRequest.class);
                var accountTenant = onboardingRequestId == null ? tenantId : OAuthApplicationTestConfig.DASHBOARD_TENANT_ID;
                if (ownerCreated && accountTenant.equals(request.tenantId()) && email.equals(request.email())
                        && password.equals(request.password())) {
                    reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(new CredentialResponse(userId)));
                } else {
                    reply(exchange, HttpStatus.FORBIDDEN, null);
                }
                return;
            }
            var tenantPath = TENANT_PATH + tenantId;
            var memberPath = tenantPath + MEMBERS_PATH + userId;
            var dashboardPath = TENANT_PATH + OAuthApplicationTestConfig.DASHBOARD_TENANT_ID;
            if ((dashboardPath + ISSUER_SUFFIX).equals(path)) {
                reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(
                        Map.of(ISSUER_KEY, OAuthApplicationTestConfig.DASHBOARD_ISSUER)));
            } else if ((tenantPath + ISSUER_SUFFIX).equals(path)) {
                reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(Map.of(ISSUER_KEY, issuer)));
            } else if ((memberPath + AUTHORITY_SUFFIX).equals(path)) {
                reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(
                        new UserAuthorityResponse(tenantRole(), completed, false)));
            } else if ((memberPath + ROLE_SUFFIX).equals(path)) {
                var role = tenantRole();
                if (role == null) {
                    reply(exchange, HttpStatus.NOT_FOUND, null);
                } else {
                    reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(
                            new TenantRoleResponse(role)));
                }
            } else {
                reply(exchange, HttpStatus.NOT_FOUND, null);
            }
        } finally {
            exchange.close();
        }
    }

    private TenantRole tenantRole() {
        if (onboardingRequestId == null) {
            return TenantRole.ADMIN;
        }
        var membership = accessibleTenants.get(tenantId);
        return membership == null ? null : membership.role();
    }

    private void handleOnboarding(HttpExchange exchange, String path) throws IOException {
        if (!(BEARER_PREFIX + ONBOARDING_SERVICE_TOKEN)
                .equals(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION))) {
            reply(exchange, HttpStatus.UNAUTHORIZED, null);
            return;
        }
        if (onboardingRequestId == null) {
            reply(exchange, HttpStatus.SERVICE_UNAVAILABLE, null);
            return;
        }
        if (ONBOARDING_PATH.equals(path)) {
            beginOnboarding(exchange);
        } else if (OWNER_REGISTRATION_PATH.equals(path)) {
            registerOwner(exchange);
        } else {
            completeOnboarding(exchange);
        }
    }

    private void beginOnboarding(HttpExchange exchange) throws IOException {
        beginRequests.incrementAndGet();
        var request = objectMapper.readValue(exchange.getRequestBody(), OrganizationOnboardingRequest.class);
        if (!onboardingRequestId.equals(request.requestId()) || !email.equals(request.ownerEmail())) {
            reply(exchange, HttpStatus.BAD_REQUEST, null);
            return;
        }
        if (fail(exchange, SignupFailure.BEGIN)) {
            return;
        }
        reserved = true;
        reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(onboardingResponse()));
    }

    private void registerOwner(HttpExchange exchange) throws IOException {
        ownerRequests.incrementAndGet();
        var request = objectMapper.readValue(exchange.getRequestBody(), OrganizationOwnerRegistrationRequest.class);
        if (!reserved || !onboardingRequestId.equals(request.requestId())
                || !OAuthApplicationTestConfig.DASHBOARD_TENANT_ID.equals(request.tenantId())
                || !email.equals(request.email()) || (!ownerCreated && !password.equals(request.password()))) {
            reply(exchange, HttpStatus.BAD_REQUEST, null);
            return;
        }
        if (fail(exchange, SignupFailure.OWNER_BEFORE_COMMIT)) {
            return;
        }
        ownerCreated = true;
        if (fail(exchange, SignupFailure.OWNER_AFTER_COMMIT)) {
            return;
        }
        var returnedOwner = corruptOwnerResponse ? UUID.randomUUID() : userId;
        corruptOwnerResponse = false;
        reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(new OrganizationOwnerRegistrationResponse(returnedOwner)));
    }

    private void completeOnboarding(HttpExchange exchange) throws IOException {
        completionRequests.incrementAndGet();
        var request = objectMapper.readValue(exchange.getRequestBody(), OrganizationOnboardingCompletionRequest.class);
        if (!ownerCreated || !userId.equals(request.ownerId())) {
            reply(exchange, HttpStatus.BAD_REQUEST, null);
            return;
        }
        if (fail(exchange, SignupFailure.COMPLETE_BEFORE_COMMIT)) {
            return;
        }
        if (!completed) {
            completed = true;
            grantTenantAccess(tenantId, organizationId, issuer, TenantRole.OWNER);
        }
        if (fail(exchange, SignupFailure.COMPLETE_AFTER_COMMIT)) {
            return;
        }
        var response = (ObjectNode) objectMapper.valueToTree(onboardingResponse());
        var field = corruptCompletionField;
        corruptCompletionField = null;
        if (field != null) {
            response.put(field, UUID.randomUUID().toString());
        }
        reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(response));
    }

    private OrganizationOnboardingResponse onboardingResponse() {
        return new OrganizationOnboardingResponse(onboardingRequestId, organizationId, tenantId,
                dashboardClientId, completed ? userId : null, issuer);
    }

    private boolean fail(HttpExchange exchange, SignupFailure point) throws IOException {
        if (failure != point) {
            return false;
        }
        failure = null;
        reply(exchange, HttpStatus.SERVICE_UNAVAILABLE, null);
        return true;
    }

    private void reply(HttpExchange exchange, HttpStatus status, byte[] body) throws IOException {
        if (body == null) {
            exchange.sendResponseHeaders(status.value(), NO_RESPONSE_BODY);
            return;
        }
        exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        exchange.sendResponseHeaders(status.value(), body.length);
        exchange.getResponseBody().write(body);
    }

    @Override
    public void close() {
        server.stop(STOP_DELAY_SECONDS);
    }
}
