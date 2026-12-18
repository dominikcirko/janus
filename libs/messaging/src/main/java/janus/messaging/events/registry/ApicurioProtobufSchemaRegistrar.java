package janus.messaging.events.registry;

import com.google.protobuf.Descriptors.FileDescriptor;
import janus.messaging.events.registry.dto.RegisteredArtifact;
import janus.messaging.events.registry.dto.SchemaContent;
import janus.messaging.events.registry.dto.SchemaReference;
import janus.messaging.events.registry.exception.SchemaRegistryException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class ApicurioProtobufSchemaRegistrar {

    private static final String GROUPS_PATH = "/groups";
    private static final String GROUP_RULES_PATH = "/groups/{groupId}/rules";
    private static final String GROUP_RULE_PATH = GROUP_RULES_PATH + "/{ruleType}";
    private static final String ARTIFACTS_PATH = "/groups/{groupId}/artifacts";
    private static final String PROTOBUF_ARTIFACT_TYPE = "PROTOBUF";
    private static final String PROTOBUF_CONTENT_TYPE = "application/x-protobuf";
    private static final String FIND_OR_CREATE_VERSION = "FIND_OR_CREATE_VERSION";
    private static final String FULL_RULE_CHECKS = "FULL";
    private static final String COMPATIBILITY_POLICY = "BACKWARD_TRANSITIVE";

    private final RestClient registryClient;

    void register(String groupId, FileDescriptor root) {
        try {
            createGroupIfMissing(groupId);
            configureGroupRule(groupId, "VALIDITY", FULL_RULE_CHECKS);
            configureGroupRule(groupId, "COMPATIBILITY", COMPATIBILITY_POLICY);
            configureGroupRule(groupId, "INTEGRITY", FULL_RULE_CHECKS);
            registerSchema(groupId, root, new HashMap<>());
        } catch (RestClientException ex) {
            throw new SchemaRegistryException("Could not register Protobuf schemas in group " + groupId, ex);
        }
    }

    private void createGroupIfMissing(String groupId) {
        try {
            registryClient.post()
                    .uri(GROUPS_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("groupId", groupId))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Conflict _) {
            // the group already exists; continue with its rules and schemas
        }
    }

    private void configureGroupRule(String groupId, String ruleType, String config) {
        var rule = Map.of("ruleType", ruleType, "config", config);
        try {
            registryClient.post()
                    .uri(GROUP_RULES_PATH, groupId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(rule)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Conflict _) {
            registryClient.put()
                    .uri(GROUP_RULE_PATH, groupId, ruleType)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(rule)
                    .retrieve()
                    .toBodilessEntity();
        }
    }

    private SchemaReference registerSchema(String groupId, FileDescriptor schema,
                                          Map<String, SchemaReference> registered) {
        var existing = registered.get(schema.getName());
        if (existing != null) {
            return existing;
        }

        var references = new ArrayList<SchemaReference>();
        for (var dependency : schema.getDependencies()) {
            references.add(registerSchema(groupId, dependency, registered));
        }

        var content = new SchemaContent(readSchema(schema), PROTOBUF_CONTENT_TYPE, references);
        var request = Map.of(
                "artifactId", schema.getName(),
                "artifactType", PROTOBUF_ARTIFACT_TYPE,
                "firstVersion", Map.of("content", content));
        var response = registryClient.post()
                .uri(builder -> builder.path(ARTIFACTS_PATH)
                        .queryParam("ifExists", FIND_OR_CREATE_VERSION)
                        .build(groupId))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(RegisteredArtifact.class);

        if (response == null || response.version() == null || response.version().version() == null
                || response.version().version().isBlank()) {
            throw new InvalidServiceResponseException(
                    "Schema registry returned no version for " + schema.getName());
        }

        var reference = new SchemaReference(groupId, schema.getName(), response.version().version(), schema.getName());
        registered.put(schema.getName(), reference);
        log.info("Registered Protobuf schema {} version {}", reference.artifactId(), reference.version());
        return reference;
    }

    private String readSchema(FileDescriptor schema) {
        var resource = new ClassPathResource(schema.getName(), ApicurioProtobufSchemaRegistrar.class.getClassLoader());
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new SchemaRegistryException("Could not read Protobuf schema " + schema.getName(), ex);
        }
    }
}
