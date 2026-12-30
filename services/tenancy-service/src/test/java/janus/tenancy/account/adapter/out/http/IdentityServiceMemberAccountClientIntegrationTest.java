package janus.tenancy.account.adapter.out.http;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ServiceUnavailableException;
import janus.common.identity.dto.AccountResponse;
import janus.common.identity.dto.AccountLookupRequest;
import janus.common.identity.dto.AccountSearchRequest;
import janus.tenancy.account.adapter.out.http.testhelper.AccountDirectoryHttpTestConfig;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toSet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

@SpringJUnitConfig(AccountDirectoryHttpTestConfig.class)
@TestPropertySource(properties = {
        "janus.accounts.service-url=https://identity.example.test",
        "janus.security.audience=tenancy-directory-test",
        "janus.security.tenant-issuer-service-url=https://tenancy.example.test",
        "janus.security.tenant-issuer-service-token=account-directory-test-token",
        "janus.security.protected-paths[0]=/api/*"
})
public class IdentityServiceMemberAccountClientIntegrationTest {

    private static final UUID FIRST_ID = UUID.fromString("5dbb252e-8ee8-44b5-926c-66763b49b6a4");
    private static final UUID SECOND_ID = UUID.fromString("76e7a9c5-f1e7-479c-9e4b-c88a71dcdf2a");
    private static final UUID EXCLUDED_ID = UUID.fromString("40930bd2-567b-48e8-9030-4c8b7b97e1d8");
    private static final String BASE_URL = "https://identity.example.test";
    private static final String LOOKUP_PATH = "/internal/accounts/lookup";
    private static final String SEARCH_PATH = "/internal/accounts/search";
    private static final String AUTHORIZATION = "Bearer account-directory-test-token";
    private static final String QUERY = " MeMbEr!%_ ";
    private static final String NAME = "Member";
    private static final String FIRST_EMAIL = "first@example.test";
    private static final String SECOND_EMAIL = "second@example.test";
    private static final String PICTURE = "https://pictures.example.test/member.png";
    private static final String INDEXED_EMAIL = "member-%02d@example.test";
    private static final String UPSTREAM_DETAILS = "private upstream details and account-directory-test-token";
    private static final String INVALID_RESPONSE_CODE = "INVALID_SERVICE_RESPONSE";
    private static final String UNAVAILABLE_CODE = "SERVICE_UNAVAILABLE";
    private static final String ACCOUNT_TEMPLATE =
            "{\"userId\":\"%s\",\"displayName\":\"%s\",\"email\":\"%s\",\"pictureUri\":\"%s\",\"active\":%s}";
    private static final String FIRST_ACCOUNT = ACCOUNT_TEMPLATE.formatted(FIRST_ID, NAME, FIRST_EMAIL, PICTURE, true);
    private static final String SECOND_ACCOUNT = ACCOUNT_TEMPLATE.formatted(SECOND_ID, NAME, SECOND_EMAIL, PICTURE, true);
    private static final String EMPTY_RESPONSE = "[]";
    private static final String PARTIAL_RESPONSE = "[";
    private static final String ARRAY_TEMPLATE = "[%s]";
    private static final String PAIR_TEMPLATE = "[%s,%s]";
    private static final String LOOKUP_REQUEST = "{\"userIds\":[\"%s\",\"%s\"],\"query\":null,\"activeOnly\":false}"
            .formatted(FIRST_ID, SECOND_ID);
    private static final String INCLUDED_SEARCH_REQUEST =
            "{\"userIds\":[\"%s\",\"%s\"],\"query\":\"%s\",\"activeOnly\":true}".formatted(FIRST_ID, SECOND_ID, QUERY);
    private static final String EXCLUDED_SEARCH_REQUEST = "{\"excludedUserIds\":[\"%s\"],\"query\":\"%s\"}"
            .formatted(EXCLUDED_ID, QUERY);
    private static final int CONNECT_SECONDS = 3;
    private static final int FIRST_INDEX = 0;
    private static final int RESULT_LIMIT = 20;
    private static final int EXCESS_RESULTS = 21;
    private static final long UUID_PREFIX = 1L;
    private static final List<Operation> OPERATIONS = List.of(Operation.values());
    private static final List<Operation> SEARCH_OPERATIONS = List.of(Operation.INCLUDED_SEARCH, Operation.EXCLUDED_SEARCH);
    private static final List<HttpStatus> NON_OK_STATUSES =
            List.of(HttpStatus.CREATED, HttpStatus.ACCEPTED, HttpStatus.NO_CONTENT, HttpStatus.FOUND);
    private static final List<HttpStatus> ERROR_STATUSES = List.of(HttpStatus.BAD_REQUEST, HttpStatus.UNAUTHORIZED,
            HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND, HttpStatus.TOO_MANY_REQUESTS,
            HttpStatus.INTERNAL_SERVER_ERROR, HttpStatus.SERVICE_UNAVAILABLE);
    private static final List<String> UNDECODABLE_RESPONSES =
            List.of("{", "[{\"userId\":\"not-a-uuid\"}]", "{\"accounts\":[]}");

    @Autowired
    private MemberAccountDirectory accounts;
    @Autowired
    private MockRestServiceServer server;
    @Autowired
    @Qualifier("accountDirectoryHttpClient")
    private HttpClient httpClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        server.reset();
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void testWhenHttpClientConfigured_thenBoundConnectionTimeAndNeverFollowRedirects() {
        assertEquals(Duration.ofSeconds(CONNECT_SECONDS), httpClient.connectTimeout().orElseThrow());
        assertEquals(HttpClient.Redirect.NEVER, httpClient.followRedirects());
    }

    @ParameterizedTest
    @FieldSource("OPERATIONS")
    void testWhenAccountsReturned_thenUseConfiguredServiceCredentialAndPreserveProfilesAndOrder(Operation operation) {
        expect(operation).andRespond(withStatus(HttpStatus.OK)
                .body(PAIR_TEMPLATE.formatted(SECOND_ACCOUNT, FIRST_ACCOUNT)).contentType(MediaType.APPLICATION_JSON));

        assertEquals(List.of(new MemberAccount(SECOND_ID, NAME, SECOND_EMAIL, PICTURE, true),
                new MemberAccount(FIRST_ID, NAME, FIRST_EMAIL, PICTURE, true)), invoke(operation));
    }

    @Test
    void testWhenExistingAccountInactiveAndOptionalProfileAbsent_thenKeepItInLookup() {
        var body = "[{\"userId\":\"%s\",\"displayName\":null,\"email\":\"%s\",\"pictureUri\":null,\"active\":false}]"
                .formatted(FIRST_ID, FIRST_EMAIL);
        expect(Operation.LOOKUP).andRespond(withStatus(HttpStatus.OK).body(body).contentType(MediaType.APPLICATION_JSON));

        assertEquals(List.of(new MemberAccount(FIRST_ID, null, FIRST_EMAIL, null, false)), invoke(Operation.LOOKUP));
    }

    @Test
    void testWhenLookupIdsEmpty_thenSkipIdentityService() {
        assertTrue(accounts.findAccounts(Set.of()).isEmpty());
        assertTrue(accounts.searchAccounts(Set.of(), QUERY).isEmpty());
    }

    @Test
    void testWhenExcludedIdsEmpty_thenStillSearchIdentityService() {
        expect(SEARCH_PATH, "{\"excludedUserIds\":[],\"query\":\"%s\"}".formatted(QUERY))
                .andRespond(withStatus(HttpStatus.OK).body(ARRAY_TEMPLATE.formatted(FIRST_ACCOUNT))
                        .contentType(MediaType.APPLICATION_JSON));

        assertEquals(List.of(new MemberAccount(FIRST_ID, NAME, FIRST_EMAIL, PICTURE, true)),
                accounts.searchAccountsExcluding(Set.of(), QUERY));
    }

    @ParameterizedTest
    @FieldSource("OPERATIONS")
    void testWhenNoAccountsMatch_thenReturnEmptyResult(Operation operation) {
        expect(operation).andRespond(withStatus(HttpStatus.OK).body(EMPTY_RESPONSE).contentType(MediaType.APPLICATION_JSON));

        assertTrue(invoke(operation).isEmpty());
    }

    @ParameterizedTest
    @FieldSource("NON_OK_STATUSES")
    void testWhenResponseStatusNotOk_thenRejectAccountDetails(HttpStatus status) {
        expect(Operation.LOOKUP).andRespond(withStatus(status).body(ARRAY_TEMPLATE.formatted(FIRST_ACCOUNT))
                .contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(Operation.LOOKUP);
    }

    @Test
    void testWhenResponseBodyAbsent_thenRejectInsteadOfReturningEmptyAccounts() {
        expect(Operation.LOOKUP).andRespond(withStatus(HttpStatus.OK));

        assertInvalidResponse(Operation.LOOKUP);
    }

    @ParameterizedTest
    @MethodSource("invalidAccountResponses")
    void testWhenSummaryInvalid_thenRejectEntireResponseWithoutPartialProfiles(String body) {
        expect(Operation.LOOKUP).andRespond(withStatus(HttpStatus.OK).body(body).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(Operation.LOOKUP);
    }

    @ParameterizedTest
    @FieldSource("SEARCH_OPERATIONS")
    void testWhenCandidateInactive_thenRejectSearchResponse(Operation operation) {
        var body = ARRAY_TEMPLATE.formatted(ACCOUNT_TEMPLATE.formatted(FIRST_ID, NAME, FIRST_EMAIL, PICTURE, false));
        expect(operation).andRespond(withStatus(HttpStatus.OK).body(body).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(operation);
    }

    @Test
    void testWhenExcludedAccountReturned_thenRejectSearchResponse() {
        var body = ARRAY_TEMPLATE.formatted(ACCOUNT_TEMPLATE.formatted(EXCLUDED_ID, NAME, FIRST_EMAIL, PICTURE, true));
        expect(Operation.EXCLUDED_SEARCH).andRespond(withStatus(HttpStatus.OK).body(body).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(Operation.EXCLUDED_SEARCH);
    }

    @ParameterizedTest
    @MethodSource("searchResultBounds")
    void testWhenSearchResponseAtOrAboveLimit_thenAcceptOnlyBoundedResults(Operation operation, int count) {
        var responses = createAccountResponses(count);
        var ids = responses.stream().map(AccountResponse::userId).collect(toSet());
        var path = operation == Operation.INCLUDED_SEARCH ? LOOKUP_PATH : SEARCH_PATH;
        Object request = operation == Operation.INCLUDED_SEARCH
                ? new AccountLookupRequest(ids, QUERY, true)
                : new AccountSearchRequest(Set.of(), QUERY);
        expect(path, objectMapper.writeValueAsString(request)).andRespond(withStatus(HttpStatus.OK)
                .body(objectMapper.writeValueAsString(responses)).contentType(MediaType.APPLICATION_JSON));

        Supplier<List<MemberAccount>> requestAccounts = operation == Operation.INCLUDED_SEARCH
                ? () -> accounts.searchAccounts(ids, QUERY) : () -> accounts.searchAccountsExcluding(Set.of(), QUERY);
        if (count > RESULT_LIMIT) {
            assertThrows(InvalidServiceResponseException.class, requestAccounts::get);
        } else {
            assertEquals(responses.stream().map(AccountResponse::userId).toList(),
                    requestAccounts.get().stream().map(MemberAccount::userId).toList());
        }
    }

    @Test
    void testWhenProfileBatchExceedsSearchLimit_thenReturnAllRequestedProfiles() {
        var responses = createAccountResponses(EXCESS_RESULTS);
        var ids = responses.stream().map(AccountResponse::userId).collect(toSet());
        var request = new AccountLookupRequest(ids, null, false);
        expect(LOOKUP_PATH, objectMapper.writeValueAsString(request)).andRespond(withStatus(HttpStatus.OK)
                .body(objectMapper.writeValueAsString(responses)).contentType(MediaType.APPLICATION_JSON));

        assertEquals(ids, accounts.findAccounts(ids).keySet());
    }

    @ParameterizedTest
    @FieldSource("ERROR_STATUSES")
    void testWhenIdentityRejectsRequestOrFails_thenReportSafeServiceFailure(HttpStatus status) {
        expect(Operation.LOOKUP).andRespond(withStatus(status).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));

        assertUnavailable();
    }

    @Test
    void testWhenRequestTimesOut_thenReportUnavailableWithoutUpstreamDetails() {
        expect(Operation.LOOKUP).andRespond(withException(new SocketTimeoutException(UPSTREAM_DETAILS)));

        assertUnavailable();
    }

    @Test
    void testWhenConnectionTimesOutDuringJsonReading_thenReportUnavailableInsteadOfInvalidResponse() {
        var partialBody = new ByteArrayInputStream(PARTIAL_RESPONSE.getBytes(StandardCharsets.UTF_8));
        var failedBody = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new SocketTimeoutException(UPSTREAM_DETAILS);
            }
        };
        expect(Operation.LOOKUP).andRespond(withStatus(HttpStatus.OK)
                .body(new InputStreamResource(new SequenceInputStream(partialBody, failedBody)))
                .contentType(MediaType.APPLICATION_JSON));

        assertUnavailable();
    }

    @Test
    void testWhenAccountResponseContentTypeUnsupported_thenReportInvalidServiceResponse() {
        expect(Operation.LOOKUP).andRespond(withStatus(HttpStatus.OK)
                .body(ARRAY_TEMPLATE.formatted(FIRST_ACCOUNT)).contentType(MediaType.TEXT_PLAIN));

        assertInvalidResponse(Operation.LOOKUP);
    }

    @ParameterizedTest
    @FieldSource("UNDECODABLE_RESPONSES")
    void testWhenIdentityReturnsMalformedAccountJson_thenReportInvalidServiceResponse(String body) {
        expect(Operation.LOOKUP).andRespond(withStatus(HttpStatus.OK).body(body).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(Operation.LOOKUP);
    }

    private List<MemberAccount> invoke(Operation operation) {
        return switch (operation) {
            case LOOKUP -> new ArrayList<>(accounts.findAccounts(Set.of(FIRST_ID, SECOND_ID)).values());
            case INCLUDED_SEARCH -> accounts.searchAccounts(Set.of(FIRST_ID, SECOND_ID), QUERY);
            case EXCLUDED_SEARCH -> accounts.searchAccountsExcluding(Set.of(EXCLUDED_ID), QUERY);
        };
    }

    private ResponseActions expect(Operation operation) {
        return switch (operation) {
            case LOOKUP -> expect(LOOKUP_PATH, LOOKUP_REQUEST);
            case INCLUDED_SEARCH -> expect(LOOKUP_PATH, INCLUDED_SEARCH_REQUEST);
            case EXCLUDED_SEARCH -> expect(SEARCH_PATH, EXCLUDED_SEARCH_REQUEST);
        };
    }

    private ResponseActions expect(String path, String requestJson) {
        return server.expect(requestTo(BASE_URL + path)).andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON)).andExpect(content().json(requestJson));
    }

    private void assertInvalidResponse(Operation operation) {
        var exception = assertThrows(InvalidServiceResponseException.class, () -> invoke(operation));
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
        assertEquals(INVALID_RESPONSE_CODE, exception.getErrorCode());
        assertNull(exception.getCause());
    }

    private void assertUnavailable() {
        var exception = assertThrows(ServiceUnavailableException.class, () -> invoke(Operation.LOOKUP));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getHttpStatus());
        assertEquals(UNAVAILABLE_CODE, exception.getErrorCode());
        assertFalse(exception.getMessage().contains(UPSTREAM_DETAILS));
        assertNull(exception.getCause());
    }

    private static Stream<Arguments> invalidAccountResponses() {
        var mapper = new ObjectMapper();
        var missingId = new AccountResponse(null, NAME, FIRST_EMAIL, PICTURE, true);
        var missingEmail = new AccountResponse(FIRST_ID, NAME, null, PICTURE, true);
        var blankEmail = new AccountResponse(FIRST_ID, NAME, " ", PICTURE, true);
        return Stream.of(Arguments.of("[null]"),
                Arguments.of(mapper.writeValueAsString(List.of(missingId))),
                Arguments.of(mapper.writeValueAsString(List.of(missingEmail))),
                Arguments.of(mapper.writeValueAsString(List.of(blankEmail))),
                Arguments.of(ARRAY_TEMPLATE.formatted(ACCOUNT_TEMPLATE.formatted(EXCLUDED_ID, NAME, FIRST_EMAIL, PICTURE, true))),
                Arguments.of(PAIR_TEMPLATE.formatted(FIRST_ACCOUNT, FIRST_ACCOUNT)),
                Arguments.of("[%s,null]".formatted(FIRST_ACCOUNT)));
    }

    private static Stream<Arguments> searchResultBounds() {
        return SEARCH_OPERATIONS.stream().flatMap(operation -> Stream.of(
                Arguments.of(operation, RESULT_LIMIT), Arguments.of(operation, EXCESS_RESULTS)));
    }

    private static List<AccountResponse> createAccountResponses(int count) {
        return IntStream.range(FIRST_INDEX, count).mapToObj(index -> new AccountResponse(
                new UUID(UUID_PREFIX, index), NAME, INDEXED_EMAIL.formatted(index), null, true)).toList();
    }

    private enum Operation {
        LOOKUP, INCLUDED_SEARCH, EXCLUDED_SEARCH
    }
}
