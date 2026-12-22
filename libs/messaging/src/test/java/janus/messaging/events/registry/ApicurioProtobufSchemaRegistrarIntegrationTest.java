package janus.messaging.events.registry;

import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.Descriptors.FileDescriptor;
import com.google.protobuf.TimestampProto;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.events.authentication.v1.LoginFailedProto;
import janus.events.authentication.v1.LoginFailureReasonProto;
import janus.events.v1.ActorTypeProto;
import janus.events.v1.EventActorProto;
import janus.events.v1.EventTargetProto;
import janus.events.v1.EventTypeProto;
import janus.events.v1.RequestContextProto;
import janus.events.v1.SecurityEventProto;
import janus.events.v1.TargetTypeProto;
import janus.messaging.events.registry.exception.SchemaRegistryException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ApicurioProtobufSchemaRegistrarIntegrationTest {

    private static final String BASE_URL = "http://registry.example/apis/registry/v3";
    private static final String GROUP_ID = SecurityEventSchema.GROUP_ID;
    private static final String GROUPS_URL = BASE_URL + "/groups";
    private static final String RULES_URL = GROUPS_URL + "/" + GROUP_ID + "/rules";
    private static final String ARTIFACTS_URL = GROUPS_URL + "/" + GROUP_ID
            + "/artifacts?ifExists=FIND_OR_CREATE_VERSION";
    private static final String VERSION = "7";
    private static final String REGISTERED_RESPONSE = "{\"version\":{\"version\":\"%s\",\"ignored\":true}}"
            .formatted(VERSION);
    private static final String COMPATIBILITY_RULE = "COMPATIBILITY";
    private static final String FULL_RULE = "FULL";
    private static final String COMPATIBILITY_POLICY = "BACKWARD_TRANSITIVE";
    private static final String COMBINED_SCHEMA = "registry/combined_events.proto";
    private static final String MISSING_SCHEMA = "registry/missing.proto";
    private static final String TEST_PROTO_PACKAGE = "janus.messaging.test";
    private static final String PROTO_SYNTAX = "proto3";
    private static final String PROTOBUF_TYPE = "PROTOBUF";
    private static final String PROTOBUF_CONTENT_TYPE = "application/x-protobuf";
    private static final String REFERENCE_PATH = "$.firstVersion.content.references[%d].";
    private static final String RULE_TYPE_PATH = "$.ruleType";
    private static final String RULE_CONFIG_PATH = "$.config";
    private static final String FAILURE_MESSAGE = "Registry connection failed";
    private static final int FIRST_INDEX = 0;
    private static final List<String> RULES = List.of("VALIDITY", COMPATIBILITY_RULE, "INTEGRITY");
    private static final List<String> INVALID_RESPONSES = List.of("", "{}", "{\"version\":null}",
            "{\"version\":{}}", "{\"version\":{\"version\":\" \"}}");
    private static final List<FileDescriptor> SCHEMAS_IN_DEPENDENCY_ORDER = List.of(
            TimestampProto.getDescriptor(), LoginFailureReasonProto.getDescriptor(), LoginFailedProto.getDescriptor(),
            ActorTypeProto.getDescriptor(), EventActorProto.getDescriptor(), TargetTypeProto.getDescriptor(),
            EventTargetProto.getDescriptor(), EventTypeProto.getDescriptor(), RequestContextProto.getDescriptor(),
            SecurityEventProto.getDescriptor());

    private MockRestServiceServer server;
    private ApicurioProtobufSchemaRegistrar registrar;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        registrar = new ApicurioProtobufSchemaRegistrar(builder.build());
    }

    @AfterEach
    void tearDown() {
        server.verify();
    }

    @Test
    void testWhenSchemasRegistered_thenPublishDependenciesBeforeRootWithReturnedVersions() throws Exception {
        expectGroupAndRules(false);
        for (var schema : SCHEMAS_IN_DEPENDENCY_ORDER) {
            expectArtifact(schema).andRespond(withSuccess(REGISTERED_RESPONSE, MediaType.APPLICATION_JSON));
        }

        registrar.register(GROUP_ID, SecurityEventProto.getDescriptor());
    }

    @Test
    void testWhenDependencySharedAcrossSchemas_thenRegisterItOnce() throws Exception {
        var descriptor = FileDescriptorProto.newBuilder().setName(COMBINED_SCHEMA).setPackage(TEST_PROTO_PACKAGE)
                .setSyntax(PROTO_SYNTAX).addDependency(SecurityEventProto.getDescriptor().getName())
                .addDependency(EventActorProto.getDescriptor().getName()).build();
        var combined = FileDescriptor.buildFrom(descriptor,
                new FileDescriptor[]{SecurityEventProto.getDescriptor(), EventActorProto.getDescriptor()});
        expectGroupAndRules(false);
        for (var schema : SCHEMAS_IN_DEPENDENCY_ORDER) {
            expectArtifact(schema).andRespond(withSuccess(REGISTERED_RESPONSE, MediaType.APPLICATION_JSON));
        }
        expectArtifact(combined).andRespond(withSuccess(REGISTERED_RESPONSE, MediaType.APPLICATION_JSON));

        registrar.register(GROUP_ID, combined);
    }

    @Test
    void testWhenGroupAndRulesExist_thenUpdatePoliciesAndContinueRegistration() throws Exception {
        expectGroupAndRules(true);
        for (var schema : SCHEMAS_IN_DEPENDENCY_ORDER) {
            expectArtifact(schema).andRespond(withSuccess(REGISTERED_RESPONSE, MediaType.APPLICATION_JSON));
        }

        registrar.register(GROUP_ID, SecurityEventProto.getDescriptor());
    }

    @ParameterizedTest
    @FieldSource("INVALID_RESPONSES")
    void testWhenRegistryReturnsNoVersion_thenRejectResponse(String response) throws Exception {
        var descriptor = SecurityEventProto.getDescriptor();
        expectGroupAndRules(false);
        expectArtifact(TimestampProto.getDescriptor()).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        assertThrows(InvalidServiceResponseException.class,
                () -> registrar.register(GROUP_ID, descriptor));
    }

    @Test
    void testWhenRegistryRejectsSchema_thenPreserveHttpFailure() throws Exception {
        var descriptor = SecurityEventProto.getDescriptor();
        expectGroupAndRules(false);
        expectArtifact(TimestampProto.getDescriptor()).andRespond(withStatus(HttpStatus.CONFLICT));

        var exception = assertThrows(SchemaRegistryException.class,
                () -> registrar.register(GROUP_ID, descriptor));

        var cause = assertInstanceOf(HttpClientErrorException.class, exception.getCause());
        assertEquals(HttpStatus.CONFLICT, cause.getStatusCode());
    }

    @Test
    void testWhenConnectionFails_thenPreserveTransportCause() {
        var descriptor = SecurityEventProto.getDescriptor();
        var failure = new IOException(FAILURE_MESSAGE);
        server.expect(requestTo(GROUPS_URL)).andExpect(method(HttpMethod.POST)).andRespond(withException(failure));

        var exception = assertThrows(SchemaRegistryException.class,
                () -> registrar.register(GROUP_ID, descriptor));

        var cause = assertInstanceOf(ResourceAccessException.class, exception.getCause());
        assertSame(failure, cause.getCause());
    }

    @Test
    void testWhenRegistryResponseMalformed_thenPreserveConversionFailure() throws Exception {
        var descriptor = SecurityEventProto.getDescriptor();
        expectGroupAndRules(false);
        expectArtifact(TimestampProto.getDescriptor()).andRespond(withSuccess("{", MediaType.APPLICATION_JSON));

        var exception = assertThrows(SchemaRegistryException.class,
                () -> registrar.register(GROUP_ID, descriptor));

        assertInstanceOf(RestClientException.class, exception.getCause());
    }

    @Test
    void testWhenSchemaResourceMissing_thenFailBeforePostingArtifact() throws Exception {
        var descriptor = FileDescriptor.buildFrom(FileDescriptorProto.newBuilder()
                .setName(MISSING_SCHEMA).setSyntax(PROTO_SYNTAX).build(), new FileDescriptor[]{});
        expectGroupAndRules(false);

        var exception = assertThrows(SchemaRegistryException.class, () -> registrar.register(GROUP_ID, descriptor));

        assertInstanceOf(IOException.class, exception.getCause());
    }

    private void expectGroupAndRules(boolean existing) {
        server.expect(requestTo(GROUPS_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.groupId").value(GROUP_ID))
                .andRespond(withStatus(existing ? HttpStatus.CONFLICT : HttpStatus.CREATED));
        for (var rule : RULES) {
            var policy = COMPATIBILITY_RULE.equals(rule) ? COMPATIBILITY_POLICY : FULL_RULE;
            server.expect(requestTo(RULES_URL)).andExpect(method(HttpMethod.POST))
                    .andExpect(jsonPath(RULE_TYPE_PATH).value(rule)).andExpect(jsonPath(RULE_CONFIG_PATH).value(policy))
                    .andRespond(withStatus(existing ? HttpStatus.CONFLICT : HttpStatus.CREATED));
            if (existing) {
                server.expect(requestTo(RULES_URL + "/" + rule)).andExpect(method(HttpMethod.PUT))
                        .andExpect(jsonPath(RULE_TYPE_PATH).value(rule)).andExpect(jsonPath(RULE_CONFIG_PATH).value(policy))
                        .andRespond(withSuccess());
            }
        }
    }

    private ResponseActions expectArtifact(FileDescriptor schema) throws IOException {
        var source = new ClassPathResource(schema.getName()).getContentAsString(StandardCharsets.UTF_8);
        var expectation = server.expect(requestTo(ARTIFACTS_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.artifactId").value(schema.getName()))
                .andExpect(jsonPath("$.artifactType").value(PROTOBUF_TYPE))
                .andExpect(jsonPath("$.firstVersion.content.content").value(source))
                .andExpect(jsonPath("$.firstVersion.content.contentType").value(PROTOBUF_CONTENT_TYPE))
                .andExpect(jsonPath("$.firstVersion.content.references.length()").value(schema.getDependencies().size()));
        for (int index = FIRST_INDEX; index < schema.getDependencies().size(); index++) {
            var name = schema.getDependencies().get(index).getName();
            var path = REFERENCE_PATH.formatted(index);
            expectation.andExpect(jsonPath(path + "groupId").value(GROUP_ID))
                    .andExpect(jsonPath(path + "artifactId").value(name))
                    .andExpect(jsonPath(path + "version").value(VERSION))
                    .andExpect(jsonPath(path + "name").value(name));
        }
        return expectation;
    }
}
