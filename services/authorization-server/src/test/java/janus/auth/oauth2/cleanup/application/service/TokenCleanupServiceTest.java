package janus.auth.oauth2.cleanup.application.service;

import janus.auth.oauth2.cleanup.application.port.out.TokenCleanupRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
public class TokenCleanupServiceTest {

    private static final Instant CUTOFF = Instant.parse("2026-12-09T10:00:00Z");
    private static final int BATCH_SIZE = 137;
    private static final String DATABASE_FAILURE_MESSAGE = "Cleanup database unavailable";

    @Mock
    private TokenCleanupRepository repositoryMock;

    private TokenCleanupService service;

    @BeforeEach
    void setUp() {
        service = new TokenCleanupService(repositoryMock);
    }

    @Test
    void testWhenCleanupRequested_thenForwardSuppliedCutoffAndBatchSize() {
        service.cleanup(CUTOFF, BATCH_SIZE);

        verify(repositoryMock).deleteExpired(CUTOFF, BATCH_SIZE);
        verifyNoMoreInteractions(repositoryMock);
    }

    @Test
    void testWhenRepositoryFails_thenPropagateOriginalFailure() {
        var failure = new DataAccessResourceFailureException(DATABASE_FAILURE_MESSAGE);
        doThrow(failure).when(repositoryMock).deleteExpired(CUTOFF, BATCH_SIZE);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> service.cleanup(CUTOFF, BATCH_SIZE));

        assertSame(failure, exception);
        verify(repositoryMock).deleteExpired(CUTOFF, BATCH_SIZE);
        verifyNoMoreInteractions(repositoryMock);
    }
}
