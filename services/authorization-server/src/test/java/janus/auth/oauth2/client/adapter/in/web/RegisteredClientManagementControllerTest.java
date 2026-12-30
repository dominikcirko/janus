package janus.auth.oauth2.client.adapter.in.web;

import janus.auth.oauth2.client.adapter.in.web.testhelper.RegisteredClientManagementWebTestConfig;
import janus.auth.oauth2.client.application.port.usecase.RegisteredClientUseCase;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientMetadataOutput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientUpdateInput;
import janus.auth.oauth2.client.domain.exception.RegisteredClientError;
import janus.auth.oauth2.client.domain.exception.RegisteredClientException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CALLBACK;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_ID;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_URI;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.DESCRIPTION;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.SCOPE;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_CALLBACK;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_DESCRIPTION;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_URI;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createMetadataOutput;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createUpdateWithoutOptionalMetadata;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RegisteredClientController.class)
@Import(RegisteredClientManagementWebTestConfig.class)
public class RegisteredClientManagementControllerTest {

    private static final String COLLECTION = "/api/v1/clients";
    private static final String DETAIL = COLLECTION + "/" + CLIENT_ID;
    private static final String NO_STORE = "no-store";
    private static final String PAGE = "page";
    private static final String SIZE = "size";
    private static final String SORT = "sort";
    private static final String NAME_FIELD = "clientName";
    private static final String ID_FIELD = "clientId";
    private static final String NAME_DESC = NAME_FIELD + ",desc";
    private static final String ID_ASC = ID_FIELD + ",asc";
    private static final String ERROR = "$.error";
    private static final String API_ERROR = "$.error.errorCode";
    private static final String ERROR_DESCRIPTION = "$.error_description";
    private static final String RESOURCE_NOT_FOUND = "RESOURCE_NOT_FOUND";
    private static final String INVALID_REQUEST = "INVALID_REQUEST";
    private static final String INVALID_SORT_MESSAGE = "Unsupported client sort field";
    private static final String INVALID_METADATA_MESSAGE = "Invalid client metadata";
    private static final String METADATA_LENGTH = "$.length()";
    private static final String CLIENT_NAME_PATH = "$.client_name";
    private static final String CLIENT_URI_PATH = "$.client_uri";
    private static final String SCOPE_PATH = "$.scope";
    private static final String DESCRIPTION_PATH = "$.description";
    private static final String FIRST_METADATA_LENGTH = "$.content[0].length()";
    private static final String GRANTS_LENGTH = "$.grant_types.length()";
    private static final String PAGE_NUMBER = "$.page.number";
    private static final String PAGE_SIZE = "$.page.size";
    private static final String TOTAL_ELEMENTS = "$.page.totalElements";
    private static final String TOTAL_PAGES = "$.page.totalPages";
    private static final String CONTENT_LENGTH = "$.content.length()";
    private static final int FIRST_ARGUMENT = 0;
    private static final int FIRST_PAGE = 0;
    private static final int SECOND_PAGE = 1;
    private static final int PAGE_LENGTH = 2;
    private static final int TOTAL_CLIENTS = 3;
    private static final int EXPECTED_PAGES = 2;
    private static final int ONE_CLIENT = 1;
    private static final int NO_CLIENTS = 0;
    private static final int METADATA_FIELD_COUNT = 11;
    private static final int REQUIRED_METADATA_FIELD_COUNT = 7;
    private static final int GRANT_COUNT = 2;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int TOO_LONG_NAME_LENGTH = 256;
    private static final String NAME_CHARACTER = "a";
    private static final String CALLBACK_FIELD = "redirect_uris";
    private static final String MISSING_CALLBACK_REQUEST = "{}";
    private static final String NULL_CALLBACK_REQUEST = "{\"redirect_uris\":null}";
    private static final String BLANK_CALLBACK_REQUEST = "{\"redirect_uris\":[\" \" ]}";
    private static final String MALFORMED_REQUEST = "{\"redirect_uris\":";
    private static final String CLEAR_OPTIONAL_REQUEST = "{\"redirect_uris\":[\"%s\"]}".formatted(UPDATED_CALLBACK);
    private static final String VALID_UPDATE_REQUEST = """
            {
              "redirect_uris": ["%s"],
              "client_name": "%s",
              "client_uri": "%s",
              "scope": "%s",
              "description": "%s"
            }
            """.formatted(UPDATED_CALLBACK, UPDATED_NAME, UPDATED_URI, SCOPE, UPDATED_DESCRIPTION);
    private static final String METADATA_JSON_TEMPLATE = """
            {
              "client_id": "dashboard-client",
              "client_type": "CONFIDENTIAL",
              "client_status": "DISABLED",
              "redirect_uris": ["%s"],
              "token_endpoint_auth_method": "client_secret_basic",
              "grant_types": ["authorization_code", "refresh_token"],
              "response_types": ["code"],
              "client_name": "%s",
              "client_uri": "%s",
              "scope": "openid profile",
              "description": "%s"
            }
            """;
    private static final String METADATA_JSON = METADATA_JSON_TEMPLATE.formatted(CALLBACK, CLIENT_NAME, CLIENT_URI, DESCRIPTION);
    private static final List<String> INVALID_REDIRECT_REQUESTS =
            List.of(MISSING_CALLBACK_REQUEST, NULL_CALLBACK_REQUEST, BLANK_CALLBACK_REQUEST);
    private static final List<String> REQUESTED_PAGE_SIZES = List.of("20", "1000");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisteredClientUseCase serviceMock;

    @Test
    void testWhenClientRequested_thenReturnOnlyPublicMetadataAndPreventCaching() throws Exception {
        when(serviceMock.getClient(CLIENT_ID)).thenReturn(createMetadataOutput());

        mockMvc.perform(get(DETAIL))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(METADATA_JSON, JsonCompareMode.LENIENT))
                .andExpect(jsonPath(METADATA_LENGTH).value(METADATA_FIELD_COUNT))
                .andExpect(jsonPath(GRANTS_LENGTH).value(GRANT_COUNT));
    }

    @Test
    void testWhenClientsPaged_thenExposeStablePageEnvelopeAndBindRepeatedSortParameters() throws Exception {
        var pageable = PageRequest.of(SECOND_PAGE, PAGE_LENGTH,
                Sort.by(Sort.Order.desc(NAME_FIELD), Sort.Order.asc(ID_FIELD)));
        when(serviceMock.getClients(pageable))
                .thenReturn(new PageImpl<>(List.of(createMetadataOutput()), pageable, TOTAL_CLIENTS));

        mockMvc.perform(get(COLLECTION).param(PAGE, Integer.toString(SECOND_PAGE))
                        .param(SIZE, Integer.toString(PAGE_LENGTH)).param(SORT, NAME_DESC, ID_ASC))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().json("{\"content\":[%s]}".formatted(METADATA_JSON), JsonCompareMode.LENIENT))
                .andExpect(jsonPath(FIRST_METADATA_LENGTH).value(METADATA_FIELD_COUNT))
                .andExpect(jsonPath(CONTENT_LENGTH).value(ONE_CLIENT))
                .andExpect(jsonPath(PAGE_NUMBER).value(SECOND_PAGE))
                .andExpect(jsonPath(PAGE_SIZE).value(PAGE_LENGTH))
                .andExpect(jsonPath(TOTAL_ELEMENTS).value(TOTAL_CLIENTS))
                .andExpect(jsonPath(TOTAL_PAGES).value(EXPECTED_PAGES));
    }

    @ParameterizedTest
    @FieldSource("REQUESTED_PAGE_SIZES")
    void testWhenPageSizeRequested_thenApplyConfiguredDefaultOrMaximum(String requestedSize) throws Exception {
        when(serviceMock.getClients(any())).thenAnswer(invocation ->
                new PageImpl<>(List.of(), invocation.<Pageable>getArgument(FIRST_ARGUMENT), NO_CLIENTS));
        var expectedSize = requestedSize.equals(Integer.toString(DEFAULT_PAGE_SIZE))
                ? DEFAULT_PAGE_SIZE : MAX_PAGE_SIZE;

        mockMvc.perform(get(COLLECTION).param(SIZE, requestedSize))
                .andExpect(status().isOk())
                .andExpect(jsonPath(PAGE_NUMBER).value(FIRST_PAGE))
                .andExpect(jsonPath(PAGE_SIZE).value(expectedSize))
                .andExpect(jsonPath(CONTENT_LENGTH).value(NO_CLIENTS));
    }

    @Test
    void testWhenPageParametersOmitted_thenUseConfiguredDefault() throws Exception {
        when(serviceMock.getClients(PageRequest.of(FIRST_PAGE, DEFAULT_PAGE_SIZE)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(FIRST_PAGE, DEFAULT_PAGE_SIZE), NO_CLIENTS));

        mockMvc.perform(get(COLLECTION))
                .andExpect(status().isOk())
                .andExpect(jsonPath(PAGE_SIZE).value(DEFAULT_PAGE_SIZE))
                .andExpect(jsonPath(CONTENT_LENGTH).value(NO_CLIENTS));
    }

    @Test
    void testWhenUpdateValid_thenMapEveryEditableFieldAndReturnMetadataWithoutCredentials() throws Exception {
        var input = new RegisteredClientUpdateInput(Set.of(UPDATED_CALLBACK), UPDATED_NAME, UPDATED_URI,
                SCOPE, UPDATED_DESCRIPTION);
        var existing = createMetadataOutput();
        var output = new RegisteredClientMetadataOutput(CLIENT_ID, existing.type(), existing.status(),
                input.redirectUris(), existing.tokenEndpointAuthMethod(), existing.grantTypes(), existing.responseTypes(),
                UPDATED_NAME, UPDATED_URI, SCOPE, UPDATED_DESCRIPTION);
        when(serviceMock.updateClient(CLIENT_ID, input)).thenReturn(output);
        var expectedJson = METADATA_JSON_TEMPLATE.formatted(UPDATED_CALLBACK, UPDATED_NAME, UPDATED_URI, UPDATED_DESCRIPTION);

        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE_REQUEST))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().json(expectedJson, JsonCompareMode.LENIENT))
                .andExpect(jsonPath(METADATA_LENGTH).value(METADATA_FIELD_COUNT));

        verify(serviceMock).updateClient(CLIENT_ID, input);
    }

    @Test
    void testWhenOptionalFieldsOmitted_thenClearThemAndOmitNullResponseFields() throws Exception {
        var existing = createMetadataOutput();
        var output = new RegisteredClientMetadataOutput(CLIENT_ID, existing.type(), existing.status(),
                Set.of(UPDATED_CALLBACK), existing.tokenEndpointAuthMethod(), existing.grantTypes(), existing.responseTypes(),
                null, null, null, null);
        when(serviceMock.updateClient(CLIENT_ID, createUpdateWithoutOptionalMetadata())).thenReturn(output);

        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(CLEAR_OPTIONAL_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath(METADATA_LENGTH).value(REQUIRED_METADATA_FIELD_COUNT))
                .andExpect(jsonPath(CLIENT_NAME_PATH).doesNotHaveJsonPath())
                .andExpect(jsonPath(CLIENT_URI_PATH).doesNotHaveJsonPath())
                .andExpect(jsonPath(SCOPE_PATH).doesNotHaveJsonPath())
                .andExpect(jsonPath(DESCRIPTION_PATH).doesNotHaveJsonPath());

        verify(serviceMock).updateClient(CLIENT_ID, createUpdateWithoutOptionalMetadata());
    }

    @ParameterizedTest
    @FieldSource("INVALID_REDIRECT_REQUESTS")
    void testWhenRedirectArrayMissingNullOrBlank_thenRejectBeforeUseCase(String body) throws Exception {
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(jsonPath(ERROR).value(RegisteredClientError.INVALID_REDIRECT_URI.value()))
                .andExpect(jsonPath(ERROR_DESCRIPTION).isNotEmpty());

        verifyNoInteractions(serviceMock);
    }

    @ParameterizedTest
    @MethodSource("invalidMetadataRequests")
    void testWhenNameTooLongOrJsonMalformed_thenReturnProtocolErrorBeforeUseCase(String body) throws Exception {
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR).value(RegisteredClientError.INVALID_CLIENT_METADATA.value()));

        verifyNoInteractions(serviceMock);
    }

    @Test
    void testWhenClientMissing_thenReturnStandardNotFoundForDetailAndUpdate() throws Exception {
        var exception = new ResourceNotFoundException("Client", ID_FIELD, CLIENT_ID);
        when(serviceMock.getClient(CLIENT_ID)).thenThrow(exception);
        when(serviceMock.updateClient(eq(CLIENT_ID), any())).thenThrow(exception);

        mockMvc.perform(get(DETAIL)).andExpect(status().isNotFound())
                .andExpect(jsonPath(API_ERROR).value(RESOURCE_NOT_FOUND));
        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE_REQUEST))
                .andExpect(status().isNotFound()).andExpect(jsonPath(API_ERROR).value(RESOURCE_NOT_FOUND));
    }

    @Test
    void testWhenPagingRejected_thenReturnStandardBadRequest() throws Exception {
        when(serviceMock.getClients(any())).thenThrow(new InvalidRequestException(INVALID_SORT_MESSAGE));

        mockMvc.perform(get(COLLECTION)).andExpect(status().isBadRequest())
                .andExpect(jsonPath(API_ERROR).value(INVALID_REQUEST));
    }

    @Test
    void testWhenUpdateFailsBusinessValidation_thenReturnProtocolError() throws Exception {
        when(serviceMock.updateClient(eq(CLIENT_ID), any())).thenThrow(new RegisteredClientException(
                RegisteredClientError.INVALID_CLIENT_METADATA, INVALID_METADATA_MESSAGE));

        mockMvc.perform(put(DETAIL).contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(jsonPath(ERROR).value(RegisteredClientError.INVALID_CLIENT_METADATA.value()))
                .andExpect(jsonPath(ERROR_DESCRIPTION).value(INVALID_METADATA_MESSAGE));
    }

    private static Stream<Arguments> invalidMetadataRequests() {
        return Stream.of(Arguments.of(MALFORMED_REQUEST),
                Arguments.of("{\"%s\":[\"%s\"],\"client_name\":\"%s\"}".formatted(
                        CALLBACK_FIELD, CALLBACK, NAME_CHARACTER.repeat(TOO_LONG_NAME_LENGTH))));
    }
}
