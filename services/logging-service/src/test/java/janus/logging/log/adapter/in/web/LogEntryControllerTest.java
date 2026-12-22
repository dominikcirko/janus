package janus.logging.log.adapter.in.web;

import com.jayway.jsonpath.JsonPath;
import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.logging.properties.LogStreamProperties;
import janus.logging.log.adapter.in.web.mapper.LogEntryWebMapperImpl;
import janus.logging.log.application.exception.LogStreamOverflowException;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.List;

import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LogEntryController.class)
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class, LogEntryWebMapperImpl.class})
public class LogEntryControllerTest {

    private static final String LOGS_ENDPOINT = "/api/v1/logs";
    private static final String ENTRY_ENDPOINT = LOGS_ENDPOINT + "/" + TEST_EVENT_ID;
    private static final String STREAM_ENDPOINT = LOGS_ENDPOINT + "/stream";
    private static final String EVENT_ID_PATH = "$.eventId";
    private static final String DETAILS_REASON_PATH = "$.details.reason";
    private static final String FAILURE_REASON_PATH = "$.failureReason";
    private static final String FIRST_EVENT_ID_PATH = "$[0].eventId";
    private static final String FIRST_DETAILS_REASON_PATH = "$[0].details.reason";
    private static final String ERROR_CODE_PATH = "$.errorCode";
    private static final String STATUS_CODE_PATH = "$.statusCode";
    private static final String NO_STORE = "no-store";
    private static final String SSE_DATA_PREFIX = "data:";
    private static final String SSE_FRAME_END = "\n\n";
    private static final String LOG_EVENT = "event:log";
    private static final String ERROR_EVENT = "event:error";
    private static final String OVERFLOW_CODE = "LOG_STREAM_OVERFLOW";
    private static final String STREAM_FAILURE_CODE = "LOG_STREAM_FAILED";
    private static final String INTERNAL_FAILURE = "Internal database connection details";
    private static final String PAGE_PARAMETER = "page";
    private static final String SIZE_PARAMETER = "size";
    private static final String SORT_PARAMETER = "sort";
    private static final String SORT_PROPERTY = "eventType";
    private static final String REQUEST_SORT = SORT_PROPERTY + ",asc";
    private static final int REQUEST_PAGE = 2;
    private static final int REQUEST_SIZE = 3;
    private static final int LOG_INDEX = 0;
    private static final int ERROR_INDEX = 1;
    private static final int LOG_AND_ERROR_COUNT = 2;
    private static final int ERROR_ONLY_COUNT = 1;
    private static final Duration QUIET_HEARTBEAT_INTERVAL = Duration.ofHours(1);
    private static final Duration ASYNC_TIMEOUT = Duration.ofSeconds(5);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LogEntryUseCase logEntriesMock;
    @MockitoBean
    private LogStreamProperties streamPropertiesMock;

    @BeforeEach
    void setUp() {
        when(streamPropertiesMock.heartbeatInterval()).thenReturn(QUIET_HEARTBEAT_INTERVAL);
    }

    @Test
    void testWhenHistoryRequested_thenSerializeTypedDetailsAndPassPaginationToService() throws Exception {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);
        when(logEntriesMock.getLogs(any())).thenReturn(List.of(createLogEntry(event)));

        mockMvc.perform(get(LOGS_ENDPOINT)
                        .param(PAGE_PARAMETER, Integer.toString(REQUEST_PAGE))
                        .param(SIZE_PARAMETER, Integer.toString(REQUEST_SIZE))
                        .param(SORT_PARAMETER, REQUEST_SORT))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(jsonPath(FIRST_EVENT_ID_PATH).value(TEST_EVENT_ID))
                .andExpect(jsonPath(FIRST_DETAILS_REASON_PATH).value(event.getLoginFailed().getReason().name()));

        var pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(logEntriesMock).getLogs(pageable.capture());
        assertEquals(REQUEST_PAGE, pageable.getValue().getPageNumber());
        assertEquals(REQUEST_SIZE, pageable.getValue().getPageSize());
        assertEquals(Sort.by(Sort.Direction.ASC, SORT_PROPERTY), pageable.getValue().getSort());
    }

    @Test
    void testWhenEntryRequested_thenReturnNestedDetailsWithoutOldFailureReasonField() throws Exception {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);
        when(logEntriesMock.getLogEntry(TEST_EVENT_ID)).thenReturn(createLogEntry(event));

        mockMvc.perform(get(ENTRY_ENDPOINT))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(jsonPath(EVENT_ID_PATH).value(TEST_EVENT_ID))
                .andExpect(jsonPath(DETAILS_REASON_PATH).value(event.getLoginFailed().getReason().name()))
                .andExpect(jsonPath(FAILURE_REASON_PATH).doesNotExist());
    }

    @Test
    void testWhenEntryMissing_thenReturnNotFound() throws Exception {
        when(logEntriesMock.getLogEntry(TEST_EVENT_ID))
                .thenThrow(new ResourceNotFoundException("Log entry", "eventId", TEST_EVENT_ID));

        mockMvc.perform(get(ENTRY_ENDPOINT)).andExpect(status().isNotFound());
    }

    @Test
    void testWhenLiveFeedOverflowsAfterEntryIsWritten_thenWriteLogAndErrorFramesAndFinish() throws Exception {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);
        Sinks.Many<LogEntry> events = Sinks.many().unicast().onBackpressureBuffer();
        when(logEntriesMock.streamLogs()).thenReturn(events.asFlux());

        var started = mockMvc.perform(get(STREAM_ENDPOINT).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted()).andReturn();
        events.emitNext(createLogEntry(event), Sinks.EmitFailureHandler.FAIL_FAST);
        try {
            await().atMost(ASYNC_TIMEOUT).untilAsserted(() -> {
                String body = started.getResponse().getContentAsString();
                assertTrue(body.contains(LOG_EVENT));
                assertTrue(body.endsWith(SSE_FRAME_END));
            });
        } finally {
            events.tryEmitError(new LogStreamOverflowException());
        }
        var result = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().string(containsString(LOG_EVENT)))
                .andExpect(content().string(containsString(ERROR_EVENT)))
                .andReturn();

        var payloads = result.getResponse().getContentAsString().lines()
                .filter(line -> line.startsWith(SSE_DATA_PREFIX))
                .map(line -> line.substring(SSE_DATA_PREFIX.length())).toList();
        assertEquals(LOG_AND_ERROR_COUNT, payloads.size());
        assertEquals(TEST_EVENT_ID, JsonPath.<String>read(payloads.get(LOG_INDEX), EVENT_ID_PATH));
        assertEquals(event.getLoginFailed().getReason().name(),
                JsonPath.<String>read(payloads.get(LOG_INDEX), DETAILS_REASON_PATH));
        assertEquals(OVERFLOW_CODE, JsonPath.<String>read(payloads.get(ERROR_INDEX), ERROR_CODE_PATH));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE.value(),
                JsonPath.<Integer>read(payloads.get(ERROR_INDEX), STATUS_CODE_PATH));
    }

    @Test
    void testWhenLiveFeedFailsUnexpectedly_thenWriteGenericErrorWithoutInternalDetails() throws Exception {
        when(logEntriesMock.streamLogs()).thenReturn(Flux.error(new IllegalStateException(INTERNAL_FAILURE)));

        var started = mockMvc.perform(get(STREAM_ENDPOINT).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted()).andReturn();
        var result = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(ERROR_EVENT)))
                .andExpect(content().string(not(containsString(INTERNAL_FAILURE))))
                .andReturn();

        var payloads = result.getResponse().getContentAsString().lines()
                .filter(line -> line.startsWith(SSE_DATA_PREFIX))
                .map(line -> line.substring(SSE_DATA_PREFIX.length())).toList();
        assertEquals(ERROR_ONLY_COUNT, payloads.size());
        assertEquals(STREAM_FAILURE_CODE, JsonPath.<String>read(payloads.getFirst(), ERROR_CODE_PATH));
    }
}
