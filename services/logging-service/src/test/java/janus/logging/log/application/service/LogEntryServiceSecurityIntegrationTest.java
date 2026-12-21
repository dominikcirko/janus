package janus.logging.log.application.service;

import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.security.authorization.JanusApiScope;
import janus.common.security.authorization.exception.InsufficientScopeException;
import janus.common.tenancy.TenantRole;
import janus.logging.log.application.port.out.LogEntryRepository;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import janus.logging.log.application.service.testhelper.LogEntrySecurityTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import static janus.logging.log.testdata.LogEntryTestDataFactory.OTHER_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_USER_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(LogEntrySecurityTestConfig.class)
public class LogEntryServiceSecurityIntegrationTest {

    private static final int FIRST_PAGE = 0;
    private static final int PAGE_SIZE = 10;
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String ADMIN_ROLE = "ADMIN";
    private static final String OWNER_ROLE = "OWNER";
    private static final String OPERATION_NAME = "{0}";
    private static final PageRequest PAGE_REQUEST = PageRequest.of(FIRST_PAGE, PAGE_SIZE);

    @Autowired
    private LogEntryUseCase logEntries;
    @MockitoBean
    private LogEntryRepository repositoryMock;
    @MockitoBean
    private LogStream logStreamMock;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(value = TenantRole.class, names = {ADMIN_ROLE, OWNER_ROLE})
    void testWhenAdministratorHasReadScope_thenReadOnlyCurrentTenantHistory(TenantRole role) {
        authenticate(role, true);
        var entry = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));
        when(repositoryMock.findByTenantId(TEST_TENANT_ID.toString(), PAGE_REQUEST)).thenReturn(List.of(entry));
        when(repositoryMock.findByTenantIdAndEventId(TEST_TENANT_ID.toString(), TEST_EVENT_ID))
                .thenReturn(Optional.of(entry));

        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            assertEquals(List.of(entry), logEntries.getLogs(PAGE_REQUEST));
            assertSame(entry, logEntries.getLogEntry(TEST_EVENT_ID));
            return null;
        });

        verify(repositoryMock).findByTenantId(TEST_TENANT_ID.toString(), PAGE_REQUEST);
        verify(repositoryMock).findByTenantIdAndEventId(TEST_TENANT_ID.toString(), TEST_EVENT_ID);
    }

    @ParameterizedTest
    @EnumSource(value = TenantRole.class, names = {ADMIN_ROLE, OWNER_ROLE})
    void testWhenAdministratorHasReadScope_thenOpenOnlyCurrentTenantFeed(TenantRole role) {
        authenticate(role, true);
        var feed = Flux.<LogEntry>never();
        when(logStreamMock.stream(TEST_TENANT_ID)).thenReturn(feed);

        assertSame(feed, TenantContext.callWithTenant(TEST_TENANT_ID, logEntries::streamLogs));

        verify(logStreamMock).stream(TEST_TENANT_ID);
        verifyNoInteractions(repositoryMock);
    }

    @ParameterizedTest(name = OPERATION_NAME)
    @MethodSource("protectedOperations")
    void testWhenMemberHasReadScope_thenDenyOperation(String operation, Function<LogEntryUseCase, ?> action) {
        authenticate(TenantRole.MEMBER, true);

        var exception = assertThrows(AccessDeniedException.class,
                () -> TenantContext.callWithTenant(TEST_TENANT_ID, () -> action.apply(logEntries)));

        assertFalse(exception instanceof InsufficientScopeException);
        verifyNoInteractions(repositoryMock, logStreamMock);
    }

    @ParameterizedTest(name = OPERATION_NAME)
    @MethodSource("protectedOperations")
    void testWhenAdministratorLacksReadScope_thenDenyOperation(String operation, Function<LogEntryUseCase, ?> action) {
        authenticate(TenantRole.ADMIN, false);

        var exception = assertThrows(InsufficientScopeException.class,
                () -> TenantContext.callWithTenant(TEST_TENANT_ID, () -> action.apply(logEntries)));

        assertEquals(JanusApiScope.LOGS_READ, exception.getRequiredScope());
        verifyNoInteractions(repositoryMock, logStreamMock);
    }

    @Test
    void testWhenEntryIsAbsentFromCurrentTenant_thenReturnNotFound() {
        authenticate(TenantRole.ADMIN, true);
        when(repositoryMock.findByTenantIdAndEventId(TEST_TENANT_ID.toString(), OTHER_EVENT_ID))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> TenantContext.callWithTenant(TEST_TENANT_ID, () -> logEntries.getLogEntry(OTHER_EVENT_ID)));

        verify(repositoryMock).findByTenantIdAndEventId(TEST_TENANT_ID.toString(), OTHER_EVENT_ID);
    }

    private void authenticate(TenantRole role, boolean hasReadScope) {
        var authorities = new ArrayList<SimpleGrantedAuthority>();
        authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + role.name()));
        if (hasReadScope) {
            authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + JanusApiScope.LOGS_READ.value()));
        }
        SecurityContextHolder.getContext().setAuthentication(
                new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null, authorities));
    }

    private static Stream<Arguments> protectedOperations() {
        return Stream.of(
                operation("read history", service -> service.getLogs(PAGE_REQUEST)),
                operation("read entry", service -> service.getLogEntry(TEST_EVENT_ID)),
                operation("stream entries", LogEntryUseCase::streamLogs));
    }

    private static Arguments operation(String name, Function<LogEntryUseCase, ?> action) {
        return Arguments.of(name, action);
    }
}
