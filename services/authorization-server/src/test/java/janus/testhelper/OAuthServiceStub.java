package janus.testhelper;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import janus.auth.oauth2.authorization.adapter.out.http.dto.CredentialRequest;
import janus.auth.oauth2.authorization.adapter.out.http.dto.CredentialResponse;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.dto.TenantRoleResponse;
import janus.common.tenancy.dto.UserAuthorityResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public final class OAuthServiceStub implements AutoCloseable {

    public static final String SERVICE_TOKEN = "oauth-flow-service-token";
    public static final String JWKS_PATH = "/oauth2/jwks";
    private static final String LOOPBACK_ADDRESS = "127.0.0.1";
    private static final String ROOT_PATH = "/";
    private static final String AUTHENTICATION_PATH = "/internal/identity/authenticate";
    private static final String TENANT_PATH = "/internal/tenants/";
    private static final String MEMBERS_PATH = "/members/";
    private static final String AUTHORITY_SUFFIX = "/authority";
    private static final String ROLE_SUFFIX = "/role";
    private static final String ISSUER_SUFFIX = "/issuer";
    private static final String ISSUER_KEY = "issuer";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final int EPHEMERAL_PORT = 0;
    private static final int DEFAULT_BACKLOG = 0;
    private static final int STOP_DELAY_SECONDS = 0;
    private static final int NO_REQUESTS = 0;
    private static final long NO_RESPONSE_BODY = -1L;

    private final HttpServer server;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicInteger credentialRequests = new AtomicInteger(NO_REQUESTS);
    private volatile UUID tenantId;
    private volatile UUID userId;
    private volatile String email;
    private volatile String password;
    private volatile String issuer;
    private volatile String publishedJwks;

    public OAuthServiceStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress(LOOPBACK_ADDRESS, EPHEMERAL_PORT), DEFAULT_BACKLOG);
        server.createContext(ROOT_PATH, this::handle);
        server.start();
    }

    public String baseUrl() {
        return "http://" + LOOPBACK_ADDRESS + ":" + server.getAddress().getPort();
    }

    public void configure(UUID tenantId, UUID userId, String email, String password, String issuer) {
        this.tenantId = tenantId;
        this.userId = userId;
        this.email = email;
        this.password = password;
        this.issuer = issuer;
        publishedJwks = null;
        credentialRequests.set(NO_REQUESTS);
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
            if (!(BEARER_PREFIX + SERVICE_TOKEN).equals(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION))) {
                reply(exchange, HttpStatus.UNAUTHORIZED, null);
                return;
            }
            if (tenantId == null) {
                reply(exchange, HttpStatus.SERVICE_UNAVAILABLE, null);
                return;
            }
            if (AUTHENTICATION_PATH.equals(path)) {
                credentialRequests.incrementAndGet();
                var request = objectMapper.readValue(exchange.getRequestBody(), CredentialRequest.class);
                if (tenantId.equals(request.tenantId()) && email.equals(request.email())
                        && password.equals(request.password())) {
                    reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(new CredentialResponse(userId)));
                } else {
                    reply(exchange, HttpStatus.FORBIDDEN, null);
                }
                return;
            }
            var tenantPath = TENANT_PATH + tenantId;
            var memberPath = tenantPath + MEMBERS_PATH + userId;
            if ((tenantPath + ISSUER_SUFFIX).equals(path)) {
                reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(Map.of(ISSUER_KEY, issuer)));
            } else if ((memberPath + AUTHORITY_SUFFIX).equals(path)) {
                reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(
                        new UserAuthorityResponse(TenantRole.ADMIN, false, false)));
            } else if ((memberPath + ROLE_SUFFIX).equals(path)) {
                reply(exchange, HttpStatus.OK, objectMapper.writeValueAsBytes(new TenantRoleResponse(TenantRole.ADMIN)));
            } else {
                reply(exchange, HttpStatus.NOT_FOUND, null);
            }
        } finally {
            exchange.close();
        }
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
