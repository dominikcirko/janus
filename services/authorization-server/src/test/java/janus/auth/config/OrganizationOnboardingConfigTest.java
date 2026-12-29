package janus.auth.config;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import janus.auth.config.testhelper.OrganizationOnboardingHttpClientTestConfig;
import janus.auth.onboarding.application.port.out.OrganizationOnboardingClient;
import janus.auth.onboarding.application.port.out.OrganizationOwnerRegistrar;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static janus.auth.onboarding.testdata.OrganizationOnboardingTestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class OrganizationOnboardingConfigTest {

    private static final String LOOPBACK = "127.0.0.1";
    private static final String PROBE_PATH = "/probe";
    private static final String ONBOARDING_PATH = "/internal/organizations/onboarding";
    private static final String OWNER_PATH = "/internal/identity/owners/register";
    private static final String TENANCY_CLIENT = "tenancyServiceRestClient";
    private static final String IDENTITY_CLIENT = "identityServiceRestClient";
    private static final String TOKEN_PROPERTY = "janus.security.organization-onboarding-service-token=";
    private static final String CALLBACK_PROPERTY = "janus.onboarding.dashboard-redirect-uri=";
    private static final String ENVIRONMENT_PROPERTY = "janus.onboarding.tenant-environment=";
    private static final String BEARER = "Bearer ";
    private static final String PROBE_RESPONSE = "{}";
    private static final int EPHEMERAL_PORT = 0;
    private static final int DEFAULT_BACKLOG = 0;
    private static final int STOP_DELAY = 0;
    private static final long NO_RESPONSE_BODY = -1L;
    private static final List<String> INVALID_SETTINGS = List.of(
            TOKEN_PROPERTY + " ", CALLBACK_PROPERTY + CALLBACK + "#fragment", ENVIRONMENT_PROPERTY + "UNKNOWN");

    private HttpServer tenancyServer;
    private HttpServer identityServer;
    private ApplicationContextRunner contextRunner;
    private final AtomicReference<String> tenancyAuthorization = new AtomicReference<>();
    private final AtomicReference<String> identityAuthorization = new AtomicReference<>();
    private volatile boolean redirectTenancy;

    @BeforeEach
    void startServers() throws IOException {
        tenancyServer = HttpServer.create(new InetSocketAddress(LOOPBACK, EPHEMERAL_PORT), DEFAULT_BACKLOG);
        identityServer = HttpServer.create(new InetSocketAddress(LOOPBACK, EPHEMERAL_PORT), DEFAULT_BACKLOG);
        tenancyServer.createContext(ONBOARDING_PATH, exchange -> {
            exchange.getRequestBody().readAllBytes();
            tenancyAuthorization.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            if (redirectTenancy) {
                exchange.getResponseHeaders().set(HttpHeaders.LOCATION, url(identityServer) + PROBE_PATH);
                exchange.sendResponseHeaders(HttpStatus.FOUND.value(), NO_RESPONSE_BODY);
                exchange.close();
            } else {
                reply(exchange, response(OWNER_ID));
            }
        });
        identityServer.createContext(OWNER_PATH, exchange -> {
            identityAuthorization.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            reply(exchange, "{\"userId\":\"%s\"}".formatted(OWNER_ID));
        });
        tenancyServer.createContext(PROBE_PATH, exchange -> {
            tenancyAuthorization.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            reply(exchange, PROBE_RESPONSE);
        });
        identityServer.createContext(PROBE_PATH, exchange -> {
            identityAuthorization.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            reply(exchange, PROBE_RESPONSE);
        });
        tenancyServer.start();
        identityServer.start();
        contextRunner = new ApplicationContextRunner().withUserConfiguration(OrganizationOnboardingHttpClientTestConfig.class)
                .withPropertyValues("test.tenancy-url=" + url(tenancyServer), "test.identity-url=" + url(identityServer),
                        TOKEN_PROPERTY + SERVICE_TOKEN, "janus.onboarding.issuer-base-url=" + ISSUER_BASE,
                        CALLBACK_PROPERTY + CALLBACK, ENVIRONMENT_PROPERTY + ENVIRONMENT,
                        "janus.dashboard.client-id=" + CLIENT_ID);
    }

    @AfterEach
    void stopServers() {
        if (tenancyServer != null) {
            tenancyServer.stop(STOP_DELAY);
        }
        if (identityServer != null) {
            identityServer.stop(STOP_DELAY);
        }
    }

    @Test
    void testWhenOnboardingClientsCreated_thenUseCorrectServiceAndDedicatedTokenWithoutChangingBaseClients() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            var onboarding = context.getBean(OrganizationOnboardingClient.class);
            var owners = context.getBean(OrganizationOwnerRegistrar.class);

            assertEquals(REQUEST_ID, onboarding.begin(input()).requestId());
            assertEquals(OWNER_ID, owners.register(TENANT_ID, input()));
            assertEquals(OWNER_ID, onboarding.complete(REQUEST_ID, OWNER_ID).ownerId());
            assertEquals(AUTHORIZATION, tenancyAuthorization.get());
            assertEquals(AUTHORIZATION, identityAuthorization.get());

            context.getBean(TENANCY_CLIENT, RestClient.class).get().uri(PROBE_PATH).retrieve().toBodilessEntity();
            context.getBean(IDENTITY_CLIENT, RestClient.class).get().uri(PROBE_PATH).retrieve().toBodilessEntity();
            assertEquals(BEARER + OrganizationOnboardingHttpClientTestConfig.TENANCY_TOKEN, tenancyAuthorization.get());
            assertEquals(BEARER + OrganizationOnboardingHttpClientTestConfig.IDENTITY_TOKEN, identityAuthorization.get());
        });
    }

    @Test
    void testWhenTenancyRedirectsToAnotherService_thenRejectWithoutForwardingCredentials() {
        redirectTenancy = true;
        contextRunner.run(context -> {
            var client = context.getBean(OrganizationOnboardingClient.class);
            var request = input();

            assertThrows(InvalidServiceResponseException.class, () -> client.begin(request));

            assertEquals(AUTHORIZATION, tenancyAuthorization.get());
            assertNull(identityAuthorization.get());
        });
    }

    @ParameterizedTest
    @FieldSource("INVALID_SETTINGS")
    void testWhenTrustedSignupSettingsInvalid_thenFailStartupBeforeCallingServices(String property) {
        contextRunner.withPropertyValues(property).run(context -> {
            assertThat(context).hasFailed();
            var failure = context.getStartupFailure();
            assertInstanceOf(InvalidConfigurationException.class, NestedExceptionUtils.getMostSpecificCause(failure));
            assertNull(tenancyAuthorization.get());
            assertNull(identityAuthorization.get());
        });
    }

    private String url(HttpServer server) {
        return "http://" + LOOPBACK + ":" + server.getAddress().getPort();
    }

    private void reply(HttpExchange exchange, String json) throws IOException {
        try {
            var body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
            exchange.sendResponseHeaders(HttpStatus.OK.value(), body.length);
            exchange.getResponseBody().write(body);
        } finally {
            exchange.close();
        }
    }
}
