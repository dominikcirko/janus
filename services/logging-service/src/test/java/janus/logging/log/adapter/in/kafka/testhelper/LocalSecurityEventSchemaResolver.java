package janus.logging.log.adapter.in.kafka.testhelper;

import io.apicurio.registry.resolver.DefaultSchemaResolver;
import io.apicurio.registry.resolver.SchemaLookupResult;
import io.apicurio.registry.resolver.SchemaParser;
import io.apicurio.registry.resolver.client.RegistryClientFacade;
import io.apicurio.registry.resolver.data.Metadata;
import io.apicurio.registry.resolver.data.Record;
import io.apicurio.registry.resolver.strategy.ArtifactReference;
import io.apicurio.registry.utils.protobuf.schema.ProtobufSchema;
import janus.events.v1.SecurityEvent;
import janus.messaging.events.registry.SecurityEventSchema;
import org.apache.kafka.common.errors.SerializationException;

import java.util.Map;

import static org.mockito.Mockito.mock;

public class LocalSecurityEventSchemaResolver extends DefaultSchemaResolver<ProtobufSchema, SecurityEvent> {

    private static final long SCHEMA_ID = 1;
    private static final String SCHEMA_VERSION = "1";

    private SchemaLookupResult<ProtobufSchema> schema;

    @Override
    public void configure(Map<String, ?> configs, SchemaParser<ProtobufSchema, SecurityEvent> parser) {
        setClientFacade(mock(RegistryClientFacade.class));
        super.configure(configs, parser);
        var eventRecord = new Record<SecurityEvent>() {
            @Override
            public Metadata metadata() {
                return null;
            }

            @Override
            public SecurityEvent payload() {
                return SecurityEvent.getDefaultInstance();
            }
        };
        schema = SchemaLookupResult.<ProtobufSchema>builder()
                .globalId(SCHEMA_ID)
                .contentId(SCHEMA_ID)
                .groupId(SecurityEventSchema.GROUP_ID)
                .artifactId(SecurityEventSchema.ARTIFACT_ID)
                .version(SCHEMA_VERSION)
                .parsedSchema(parser.getSchemaFromData(eventRecord))
                .build();
    }

    @Override
    public SchemaLookupResult<ProtobufSchema> resolveSchema(Record<SecurityEvent> eventRecord) {
        return schema;
    }

    @Override
    public SchemaLookupResult<ProtobufSchema> resolveSchemaByArtifactReference(ArtifactReference reference) {
        boolean unknownGlobalId = reference.getGlobalId() != null && reference.getGlobalId() != SCHEMA_ID;
        boolean unknownContentId = reference.getContentId() != null && reference.getContentId() != SCHEMA_ID;
        if (unknownGlobalId || unknownContentId) {
            throw new SerializationException("Unknown schema reference: " + reference);
        }
        return schema;
    }
}
