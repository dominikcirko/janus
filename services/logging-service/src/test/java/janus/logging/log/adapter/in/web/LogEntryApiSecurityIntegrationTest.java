package janus.logging.log.adapter.in.web;

import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.common.security.authorization.JanusApiScope;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.UserAuthorityResolver;
import janus.common.security.token.VerifiedAccessToken;
import janus.common.security.token.exception.InvalidAccessTokenException;
import janus.common.tenancy.TenantRole;
import janus.logging.properties.LogStreamProperties;
import janus.logging.log.adapter.in.web.mapper.LogEntryWebMapperImpl;
import janus.logging.log.adapter.in.web.testhelper.LogEntryApiSecurityTestConfig;
import janus.logging.log.application.exception.LogStreamOverflowException;
import janus.logging.log.application.port.out.LogEntryRepository;
import janus.logging.log.application.port.usecase.model.LogEntry;
import janus.logging.log.application.service.LogEntryService;
import janus.logging.log.application.service.LogStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_CLIENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_USER_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LogEntryController.class)
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class, LogEntryWebMapperImpl.class,
        LogEntryService.class, LogEntryApiSecurityTestConfig.class})
public class LogEntryApiSecurityIntegrationTest {

    private static final String STREAM_ENDPOINT = "/api/v1/logs/stream";
    private static final String TOKEN = "test-access-token";
    private static final String BEARER = "Bearer";
    private static final String AUTHORIZATION = BEARER + " " + TOKEN;
    private static final String AUDIENCE = "janus-api";
    private static final String ISSUER = "https://janus.example.test/tenant";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String FORBIDDEN_CODE = "FORBIDDEN";
    private static final String INSUFFICIENT_SCOPE_CODE = "INSUFFICIENT_SCOPE";
    private static final String SCOPE_CHALLENGE = "Bearer error=\"insufficient_scope\", scope=\"logs:read\"";
    private static final String LOG_EVENT = "event:log";
    private static final String SSE_FRAME_END = "\n\n";
    private static final Duration QUIET_HEARTBEAT_INTERVAL = Duration.ofHours(1);
    private static final Duration ASYNC_TIMEOUT = Duration.ofSeconds(5);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccessTokenVerifier verifierMock;
    @MockitoBean
    private UserAuthorityResolver authoritiesMock;
    @MockitoBean
    private LogEntryRepository repositoryMock;
    @MockitoBean
    private LogStream logStreamMock;
    @MockitoBean
    private LogStreamProperties propertiesMock;

    @BeforeEach
    void setUp() {
        when(propertiesMock.heartbeatInterval()).thenReturn(QUIET_HEARTBEAT_INTERVAL);
    }

    @Test
    void testWhenBearerMissing_thenReturnJsonUnauthorizedWithoutOpeningFeed() throws Exception {
        mockMvc.perform(get(STREAM_ENDPOINT).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        verifyNoInteractions(verifierMock, authoritiesMock, repositoryMock, logStreamMock);
    }

    @Test
    void testWhenBearerInvalid_thenReturnJsonUnauthorizedWithoutResolvingRoles() throws Exception {
        when(verifierMock.verify(TOKEN)).thenThrow(new InvalidAccessTokenException("Token rejected"));

        mockMvc.perform(get(STREAM_ENDPOINT).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        verifyNoInteractions(authoritiesMock, repositoryMock, logStreamMock);
    }

    @Test
    void testWhenMemberHasReadScope_thenReturnJsonForbiddenWithoutOpeningFeed() throws Exception {
        authenticate(TenantRole.MEMBER, Set.of(JanusApiScope.LOGS_READ.value()));

        mockMvc.perform(get(STREAM_ENDPOINT).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(FORBIDDEN_CODE));

        verifyNoInteractions(repositoryMock, logStreamMock);
    }

    @Test
    void testWhenAdministratorLacksScope_thenReturnJsonInsufficientScopeChallenge() throws Exception {
        authenticate(TenantRole.ADMIN, Set.of());

        mockMvc.perform(get(STREAM_ENDPOINT).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, SCOPE_CHALLENGE))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INSUFFICIENT_SCOPE_CODE));

        verifyNoInteractions(repositoryMock, logStreamMock);
    }

    @Test
    void testWhenAuthorizedStreamCompletes_thenKeepAuthenticationDuringAsyncDispatchWithoutReverifyingToken()
            throws Exception {
        authenticate(TenantRole.ADMIN, Set.of(JanusApiScope.LOGS_READ.value()));
        var entry = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
        Sinks.Many<LogEntry> events = Sinks.many().unicast().onBackpressureBuffer();
        when(logStreamMock.stream(TEST_TENANT_ID)).thenReturn(events.asFlux());

        var started = mockMvc.perform(get(STREAM_ENDPOINT).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted()).andReturn();
        events.emitNext(entry, Sinks.EmitFailureHandler.FAIL_FAST);
        try {
            await().atMost(ASYNC_TIMEOUT).untilAsserted(() -> {
                String body = started.getResponse().getContentAsString();
                assertTrue(body.contains(LOG_EVENT));
                assertTrue(body.endsWith(SSE_FRAME_END));
            });
        } finally {
            events.tryEmitError(new LogStreamOverflowException());
        }
        mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string(containsString(LOG_EVENT)))
                .andExpect(content().string(containsString(TEST_EVENT_ID)));

        verify(verifierMock).verify(TOKEN);
        verify(logStreamMock).stream(TEST_TENANT_ID);
        verifyNoInteractions(repositoryMock);
    }

    private void authenticate(TenantRole role, Set<String> scopes) {
        var token = new VerifiedAccessToken(ISSUER, TEST_USER_ID.toString(), TEST_TENANT_ID,
                TEST_CLIENT_ID, Set.of(AUDIENCE), scopes);
        when(verifierMock.verify(TOKEN)).thenReturn(token);
        when(authoritiesMock.resolve(token, TEST_USER_ID))
                .thenAnswer(_ -> List.of(new SimpleGrantedAuthority(ROLE_PREFIX + role.name())));
    }
}
