package janus.common.config.security;

import jakarta.servlet.FilterChain;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.jspecify.annotations.NonNull;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStringCommands;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.SimpleRequestExpectationManager;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import tools.jackson.databind.ObjectMapper;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Stream;

import static janus.common.filters.AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_AUDIENCE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_CLOCK_SKEW_SECONDS;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_KID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_NOW;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createClaims;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createHeader;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.signToken;
import static janus.common.testdata.JwksTestDataFactory.JWKS_URI;
import static janus.common.testdata.JwksTestDataFactory.createJwk;
import static janus.common.testdata.JwksTestDataFactory.createJwks;
import static janus.common.testdata.JwksTestDataFactory.createSigningKeyPair;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
public class TokenVerifierConfigIntegrationTest {

    private static final String SERVICE_BASE_URL = "https://tenancy.example.com";
    private static final String OTHER_SERVICE_URL = "https://other-service.example.com";
    private static final String SERVICE_TOKEN = "test-tenancy-service-token";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ISSUER_ENDPOINT = SERVICE_BASE_URL + "/internal/tenants/" + TEST_TENANT_ID + "/issuer";
    private static final String ISSUER_RESPONSE = "{\"issuer\":\"%s\"}".formatted(TEST_ISSUER);
    private static final String API_PATH = "/api/*";
    private static final String ADMIN_PATH = "/admin/*";
    private static final String TEST_REQUEST_PATH = "/api/users";
    private static final String AUDIENCE_PROPERTY = "janus.security.audience";
    private static final String ISSUER_URL_PROPERTY = "janus.security.tenant-issuer-service-url";
    private static final String SERVICE_TOKEN_PROPERTY = "janus.security.tenant-issuer-service-token";
    private static final String PROTECTED_PATHS_PROPERTY = "janus.security.protected-paths";
    private static final String JWKS_URI_PROPERTY = "janus.jose.jwks-uri";
    private static final String CLOCK_SKEW_PROPERTY = "janus.security.clock-skew-seconds";
    private static final String PROPERTY_SEPARATOR = "=";
    private static final String AUTHENTICATION_FILTER_BEAN = "accessTokenAuthenticationFilter";
    private static final String TENANT_FILTER_BEAN = "tenantContextFilter";
    private static final String EXCEPTION_RESOLVER_BEAN = "handlerExceptionResolver";
    private static final String OTHER_AUDIENCE = "other-api";
    private static final String EXPIRATION_CLAIM = "exp";
    private static final int AUTHENTICATION_FILTER_ORDER = 0;
    private static final int TENANT_FILTER_ORDER = 1;
    private static final long NO_CLOCK_SKEW_SECONDS = 0;
    private static final long CUSTOM_CLOCK_SKEW_SECONDS = 2;
    private static final long EXPIRATION_OFFSET_SECONDS = 1;
    private static final String[] TEST_PROPERTIES = {
            AUDIENCE_PROPERTY + PROPERTY_SEPARATOR + TEST_AUDIENCE,
            ISSUER_URL_PROPERTY + PROPERTY_SEPARATOR + SERVICE_BASE_URL,
            SERVICE_TOKEN_PROPERTY + PROPERTY_SEPARATOR + SERVICE_TOKEN,
            PROTECTED_PATHS_PROPERTY + "[0]=" + API_PATH,
            PROTECTED_PATHS_PROPERTY + "[1]=" + ADMIN_PATH,
            JWKS_URI_PROPERTY + PROPERTY_SEPARATOR + JWKS_URI,
            CLOCK_SKEW_PROPERTY + PROPERTY_SEPARATOR + TEST_CLOCK_SKEW_SECONDS,
            "janus.cache.namespace=token-verifier-config-test",
            "janus.cache.tenant-issuer-ttl=5m"
    };

    private static KeyPair signingKeyPair;
    private static String jwksResponse;

    @Mock
    private RedisConnectionFactory connectionFactoryMock;
    @Mock
    private RedisConnection connectionMock;
    @Mock
    private RedisStringCommands stringCommandsMock;
    @Mock
    private HandlerExceptionResolver exceptionResolverMock;
    @Mock
    private HandlerExceptionResolver otherExceptionResolverMock;
    @Mock
    private FilterChain filterChainMock;

    private ApplicationContextRunner contextRunner;
    private MockRestServiceServer server;

    @BeforeAll
    static void setUpSigningKey() throws GeneralSecurityException {
        signingKeyPair = createSigningKeyPair();
        jwksResponse = createJwks(createJwk(TEST_KID, (ECPublicKey) signingKeyPair.getPublic())).toString();
    }

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        var expectations = new SimpleRequestExpectationManager();
        server = MockRestServiceServer.bindTo(builder).build(expectations);
        contextRunner = new ApplicationContextRunner()
                .withUserConfiguration(TokenVerifierConfig.class)
                .withBean(BeanPostProcessor.class, () -> new BeanPostProcessor() {
                    @Override
                    public @NonNull Object postProcessAfterInitialization(@NonNull Object bean, @NonNull String name) {
                        if ("tenancyServiceRestClient".equals(name) && bean instanceof RestClient client) {
                            var clientBuilder = client.mutate();
                            MockRestServiceServer.bindTo(clientBuilder).build(expectations);
                            return clientBuilder.build();
                        }
                        return bean;
                    }
                })
                .withBean(PropertySourcesPlaceholderConfigurer.class, PropertySourcesPlaceholderConfigurer::new)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(RedisConnectionFactory.class, () -> connectionFactoryMock)
                .withBean(EXCEPTION_RESOLVER_BEAN, HandlerExceptionResolver.class, () -> exceptionResolverMock)
                .withBean("otherExceptionResolver", HandlerExceptionResolver.class, () -> otherExceptionResolverMock)
                .withBean(RestClient.Builder.class, builder::clone,
                        definition -> definition.setScope(ConfigurableBeanFactory.SCOPE_PROTOTYPE))
                .withBean("otherServiceRestClient", RestClient.class,
                        () -> builder.clone().baseUrl(OTHER_SERVICE_URL).build());
    }

    @AfterEach
    void tearDown() {
        server.verify();
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenValidTokenReceived_thenVerifyBeforeBindingTenantWithConfiguredFilters() throws Exception {
        var token = signToken(createHeader(), createClaims(), signingKeyPair.getPrivate());
        expectKeyLookup();
        expectIssuerLookup();

        contextRunner.withPropertyValues(TEST_PROPERTIES).run(context -> {
            FilterRegistrationBean<?> authentication =
                    context.getBean(AUTHENTICATION_FILTER_BEAN, FilterRegistrationBean.class);
            FilterRegistrationBean<?> tenant = context.getBean(TENANT_FILTER_BEAN, FilterRegistrationBean.class);
            assertEquals(AUTHENTICATION_FILTER_ORDER, authentication.getOrder());
            assertEquals(TENANT_FILTER_ORDER, tenant.getOrder());
            assertEquals(Set.of(API_PATH, ADMIN_PATH), Set.copyOf(authentication.getUrlPatterns()));
            assertEquals(Set.of(API_PATH, ADMIN_PATH), Set.copyOf(tenant.getUrlPatterns()));

            var request = new MockHttpServletRequest(HttpMethod.GET.name(), TEST_REQUEST_PATH);
            request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token);
            var response = new MockHttpServletResponse();
            try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
                clock.when(Instant::now).thenReturn(TEST_NOW);

                authentication.getFilter().doFilter(request, response, (verifiedRequest, verifiedResponse) ->
                        tenant.getFilter().doFilter(verifiedRequest, verifiedResponse, (boundRequest, _) -> {
                            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
                            assertEquals(createVerifiedAccessToken(),
                                    boundRequest.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
                            filterChainMock.doFilter(boundRequest, verifiedResponse);
                        }));
            }

            verify(filterChainMock).doFilter(request, response);
            assertNull(request.getAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE));
            assertFalse(TenantContext.isBound());
            verifyNoInteractions(exceptionResolverMock, otherExceptionResolverMock);
        });
    }

    @Test
    void testWhenConfiguredAudienceDiffersFromToken_thenRejectToken() throws GeneralSecurityException {
        var token = signToken(createHeader(), createClaims(), signingKeyPair.getPrivate());
        expectKeyLookup();

        contextRunner.withPropertyValues(TEST_PROPERTIES)
                .withPropertyValues(AUDIENCE_PROPERTY + PROPERTY_SEPARATOR + OTHER_AUDIENCE).run(context -> {
                    var verifier = context.getBean(AccessTokenVerifier.class);
                    try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
                        clock.when(Instant::now).thenReturn(TEST_NOW);

                        var exception = assertThrows(InvalidAccessTokenException.class, () -> verifier.verify(token));

                        assertEquals("Token audience does not include this API", exception.getMessage());
                    }
                    verifyNoInteractions(connectionFactoryMock);
                });
    }

    @ParameterizedTest
    @MethodSource("clockSkewSettings")
    void testWhenTokenJustExpired_thenApplyConfiguredClockSkew(long clockSkewSeconds, boolean accepted)
            throws GeneralSecurityException {
        var claims = createClaims().put(EXPIRATION_CLAIM, TEST_NOW.getEpochSecond() - EXPIRATION_OFFSET_SECONDS);
        var token = signToken(createHeader(), claims, signingKeyPair.getPrivate());
        if (accepted) {
            expectKeyLookup();
            expectIssuerLookup();
        }

        contextRunner.withPropertyValues(TEST_PROPERTIES)
                .withPropertyValues(CLOCK_SKEW_PROPERTY + PROPERTY_SEPARATOR + clockSkewSeconds).run(context -> {
                    var verifier = context.getBean(AccessTokenVerifier.class);
                    try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
                        clock.when(Instant::now).thenReturn(TEST_NOW);

                        if (accepted) {
                            assertEquals(createVerifiedAccessToken(), verifier.verify(token));
                        } else {
                            var exception = assertThrows(InvalidAccessTokenException.class,
                                    () -> verifier.verify(token));
                            assertEquals("Access token has expired", exception.getMessage());
                            verifyNoInteractions(connectionFactoryMock);
                        }
                    }
                });
    }

    @ParameterizedTest
    @MethodSource("filterFailures")
    void testWhenFilterRejectsRequest_thenUseNamedExceptionResolver(
            String filterBean, Class<? extends RuntimeException> expectedException) {
        var request = new MockHttpServletRequest(HttpMethod.GET.name(), TEST_REQUEST_PATH);
        var response = new MockHttpServletResponse();
        when(exceptionResolverMock.resolveException(same(request), same(response), isNull(), any(Exception.class)))
                .thenReturn(new ModelAndView());

        contextRunner.withPropertyValues(TEST_PROPERTIES).run(context -> {
            FilterRegistrationBean<?> registration = context.getBean(filterBean, FilterRegistrationBean.class);

            registration.getFilter().doFilter(request, response, filterChainMock);

            var exceptionCaptor = ArgumentCaptor.forClass(Exception.class);
            verify(exceptionResolverMock).resolveException(same(request), same(response), isNull(),
                    exceptionCaptor.capture());
            assertInstanceOf(expectedException, exceptionCaptor.getValue());
            verifyNoInteractions(otherExceptionResolverMock, filterChainMock, connectionFactoryMock);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {AUDIENCE_PROPERTY, ISSUER_URL_PROPERTY, SERVICE_TOKEN_PROPERTY,
            PROTECTED_PATHS_PROPERTY, JWKS_URI_PROPERTY, CLOCK_SKEW_PROPERTY})
    void testWhenRequiredSettingMissing_thenFailStartup(String missingProperty) {
        var properties = Arrays.stream(TEST_PROPERTIES)
                .filter(value -> !value.startsWith(missingProperty + PROPERTY_SEPARATOR)
                        && !value.startsWith(missingProperty + "["))
                .toArray(String[]::new);

        contextRunner.withPropertyValues(properties).run(context -> {
            var failure = context.getStartupFailure();

            assertNotNull(failure);
            assertTrue(NestedExceptionUtils.getMostSpecificCause(failure).getMessage().contains(missingProperty));
            verifyNoInteractions(connectionFactoryMock, exceptionResolverMock, otherExceptionResolverMock);
        });
    }

    private void expectKeyLookup() {
        server.expect(requestTo(JWKS_URI))
                .andExpect(method(HttpMethod.GET))
                .andExpect(request -> assertNull(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION)))
                .andRespond(withSuccess(jwksResponse, MediaType.APPLICATION_JSON));
    }

    private void expectIssuerLookup() {
        when(connectionFactoryMock.getConnection()).thenReturn(connectionMock);
        when(connectionMock.stringCommands()).thenReturn(stringCommandsMock);
        server.expect(requestTo(ISSUER_ENDPOINT))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + SERVICE_TOKEN))
                .andRespond(withSuccess(ISSUER_RESPONSE, MediaType.APPLICATION_JSON));
    }

    private static Stream<Arguments> clockSkewSettings() {
        return Stream.of(Arguments.of(NO_CLOCK_SKEW_SECONDS, false),
                Arguments.of(CUSTOM_CLOCK_SKEW_SECONDS, true));
    }

    private static Stream<Arguments> filterFailures() {
        return Stream.of(Arguments.of(AUTHENTICATION_FILTER_BEAN, InvalidAccessTokenException.class),
                Arguments.of(TENANT_FILTER_BEAN, InvalidConfigurationException.class));
    }
}
