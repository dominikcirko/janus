package janus.common.filters;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.token.UserAuthorityResolver;
import janus.common.security.token.VerifiedAccessToken;
import janus.common.security.token.exception.InvalidAccessTokenException;
import janus.common.tenancy.TenantRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static janus.common.filters.AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_USER_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_SUBJECT;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_USER_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class VerifiedUserAuthenticationFilterTest {

    private static final String TEST_ENDPOINT = "/test-verified-user";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";
    private static final String USERS_READ_AUTHORITY = "SCOPE_users:read";
    private static final String USERS_WRITE_AUTHORITY = "SCOPE_users:write";
    private static final String BEARER_SCHEME = "Bearer";
    private static final String MISSING_TOKEN_MESSAGE =
            "VerifiedUserAuthenticationFilter requires a verified access token";
    private static final String INVALID_SUBJECT_MESSAGE = "Access token subject must be a user UUID";
    private static final String ROLE_LOOKUP_FAILURE_MESSAGE = "Role lookup unavailable";

    @Mock
    private UserAuthorityResolver userAuthorityResolverMock;
    @Mock
    private HandlerExceptionResolver exceptionResolverMock;
    @Mock
    private SecurityContextRepository securityContextRepositoryMock;
    @Mock
    private FilterChain filterChainMock;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private VerifiedAccessToken verifiedToken;
    private VerifiedUserAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        request = new MockHttpServletRequest(HttpMethod.GET.name(), TEST_ENDPOINT);
        response = new MockHttpServletResponse();
        verifiedToken = createVerifiedAccessToken();
        filter = new VerifiedUserAuthenticationFilter(userAuthorityResolverMock, exceptionResolverMock,
                securityContextRepositoryMock);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(TenantRole.class)
    void testWhenTokenVerified_thenPublishIdentityScopesAndResolvedRole(TenantRole role) throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, verifiedToken);
        var roleAuthority = new SimpleGrantedAuthority(ROLE_PREFIX + role.name());
        when(userAuthorityResolverMock.resolve(verifiedToken, TEST_USER_ID)).thenAnswer(_ -> List.of(roleAuthority));
        doAnswer(_ -> {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            assertInstanceOf(PreAuthenticatedAuthenticationToken.class, authentication);
            assertInstanceOf(UUID.class, authentication.getPrincipal());
            assertEquals(TEST_USER_ID, authentication.getPrincipal());
            assertEquals(TEST_SUBJECT, authentication.getName());
            assertTrue(authentication.isAuthenticated());
            assertNull(authentication.getCredentials());
            assertSame(verifiedToken, authentication.getDetails());
            var expectedAuthorities = Set.of(USERS_READ_AUTHORITY, USERS_WRITE_AUTHORITY, roleAuthority.getAuthority());
            var actualAuthorities = authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
            assertEquals(expectedAuthorities, actualAuthorities);
            assertEquals(expectedAuthorities.size(), authentication.getAuthorities().size());
            return null;
        }).when(filterChainMock).doFilter(request, response);

        filter.doFilter(request, response, filterChainMock);

        verify(userAuthorityResolverMock).resolve(verifiedToken, TEST_USER_ID);
        verify(filterChainMock).doFilter(request, response);
        verifyNoInteractions(exceptionResolverMock);
    }

    @Test
    void testWhenRolesAndScopesEmpty_thenStillAuthenticateVerifiedUser() throws Exception {
        var token = createVerifiedAccessToken(TEST_TENANT_ID, TEST_SUBJECT, Set.of());
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, token);
        when(userAuthorityResolverMock.resolve(token, TEST_USER_ID)).thenReturn(List.of());

        filter.doFilter(request, response, filterChainMock);

        var authentication = SecurityContextHolder.getContext().getAuthentication();
        assertTrue(authentication.isAuthenticated());
        assertEquals(TEST_USER_ID, authentication.getPrincipal());
        assertTrue(authentication.getAuthorities().isEmpty());
        verify(filterChainMock).doFilter(request, response);
        verifyNoInteractions(exceptionResolverMock);
    }

    @Test
    void testWhenScopeLooksLikeRole_thenKeepItAsScopeAuthority() throws Exception {
        var token = createVerifiedAccessToken(TEST_TENANT_ID, TEST_SUBJECT, Set.of(ADMIN_AUTHORITY));
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, token);
        when(userAuthorityResolverMock.resolve(token, TEST_USER_ID)).thenReturn(List.of());

        filter.doFilter(request, response, filterChainMock);

        var authentication = SecurityContextHolder.getContext().getAuthentication();
        assertEquals(List.of(new SimpleGrantedAuthority("SCOPE_ROLE_ADMIN")), List.copyOf(authentication.getAuthorities()));
        verify(filterChainMock).doFilter(request, response);
        verifyNoInteractions(exceptionResolverMock);
    }

    @Test
    void testWhenContextAlreadyPresent_thenReplaceItWithoutMutatingOriginal() throws Exception {
        var original = SecurityContextHolder.createEmptyContext();
        var originalAuthentication = new PreAuthenticatedAuthenticationToken(OTHER_USER_ID, null, List.of());
        original.setAuthentication(originalAuthentication);
        SecurityContextHolder.setContext(original);
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, verifiedToken);
        when(userAuthorityResolverMock.resolve(verifiedToken, TEST_USER_ID)).thenReturn(List.of());

        filter.doFilter(request, response, filterChainMock);

        assertNotSame(original, SecurityContextHolder.getContext());
        assertSame(originalAuthentication, original.getAuthentication());
        assertEquals(TEST_USER_ID, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
        verify(filterChainMock).doFilter(request, response);
    }

    @ParameterizedTest
    @MethodSource("invalidVerifiedTokens")
    void testWhenVerifiedTokenMissing_thenResolveConfigurationErrorAndStop(Object attribute) throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, attribute);
        when(exceptionResolverMock.resolveException(eq(request), eq(response), isNull(),
                any(InvalidConfigurationException.class))).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        var exceptionCaptor = ArgumentCaptor.forClass(InvalidConfigurationException.class);
        verify(exceptionResolverMock).resolveException(eq(request), eq(response), isNull(), exceptionCaptor.capture());
        assertEquals(MISSING_TOKEN_MESSAGE, exceptionCaptor.getValue().getMessage());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        verifyNoInteractions(userAuthorityResolverMock, filterChainMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", "service-client"})
    void testWhenSubjectNotUserUuid_thenResolveInvalidTokenAndStop(String subject) throws Exception {
        var token = createVerifiedAccessToken(TEST_TENANT_ID, subject, Set.of());
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, token);
        when(exceptionResolverMock.resolveException(eq(request), eq(response), isNull(),
                any(InvalidAccessTokenException.class))).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        var exceptionCaptor = ArgumentCaptor.forClass(InvalidAccessTokenException.class);
        verify(exceptionResolverMock).resolveException(eq(request), eq(response), isNull(), exceptionCaptor.capture());
        assertEquals(INVALID_SUBJECT_MESSAGE, exceptionCaptor.getValue().getMessage());
        assertInstanceOf(IllegalArgumentException.class, exceptionCaptor.getValue().getCause());
        assertEquals(BEARER_SCHEME, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(userAuthorityResolverMock, filterChainMock);
    }

    @Test
    void testWhenAuthorityLookupFails_thenResolveWithoutPublishingAuthentication() throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, verifiedToken);
        var failure = new InvalidServiceResponseException(ROLE_LOOKUP_FAILURE_MESSAGE);
        when(userAuthorityResolverMock.resolve(verifiedToken, TEST_USER_ID)).thenThrow(failure);
        when(exceptionResolverMock.resolveException(request, response, null, failure)).thenReturn(new ModelAndView());

        filter.doFilter(request, response, filterChainMock);

        verify(exceptionResolverMock).resolveException(request, response, null, failure);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        verifyNoInteractions(filterChainMock);
    }

    @ParameterizedTest
    @MethodSource("unresolvedFailures")
    void testWhenExceptionUnresolved_thenRethrowSameFailure(RuntimeException failure, String challenge) {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, verifiedToken);
        when(userAuthorityResolverMock.resolve(verifiedToken, TEST_USER_ID)).thenThrow(failure);

        var exception = assertThrows(RuntimeException.class, () -> filter.doFilter(request, response, filterChainMock));

        assertSame(failure, exception);
        verify(exceptionResolverMock).resolveException(request, response, null, failure);
        assertEquals(challenge, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(filterChainMock);
    }

    @ParameterizedTest
    @MethodSource("downstreamFailures")
    void testWhenDownstreamThrows_thenPropagateWithoutResolvingAgain(Exception failure) throws Exception {
        request.setAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, verifiedToken);
        when(userAuthorityResolverMock.resolve(verifiedToken, TEST_USER_ID)).thenReturn(List.of());
        doThrow(failure).when(filterChainMock).doFilter(request, response);

        var exception = assertThrows(Exception.class, () -> filter.doFilter(request, response, filterChainMock));

        assertSame(failure, exception);
        verifyNoInteractions(exceptionResolverMock);
    }

    private static Stream<Object> invalidVerifiedTokens() {
        return Stream.of(null, "unverified-access-token", TEST_USER_ID);
    }

    private static Stream<Arguments> unresolvedFailures() {
        return Stream.of(
                Arguments.of(new InvalidAccessTokenException(INVALID_SUBJECT_MESSAGE), BEARER_SCHEME),
                Arguments.of(new InvalidServiceResponseException(ROLE_LOOKUP_FAILURE_MESSAGE), null));
    }

    private static Stream<Exception> downstreamFailures() {
        return Stream.of(new ServletException("Downstream servlet failure"),
                new IOException("Downstream I/O failure"),
                new InvalidServiceResponseException("Downstream service failure"));
    }
}
