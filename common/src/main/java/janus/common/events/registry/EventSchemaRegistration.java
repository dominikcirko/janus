package janus.common.events.registry;

import janus.common.config.SchemaRegistryClientConfig;
import janus.common.events.v1.SecurityEventProto;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.web.client.RestClient;

public final class EventSchemaRegistration {

    private static final String EVENT_SCHEMA_GROUP_ID = "janus.events";

    private EventSchemaRegistration() {
    }

    public static void register() {
        try (var context = new AnnotationConfigApplicationContext(SchemaRegistryClientConfig.class)) {
            var client = context.getBean("schemaRegistryRestClient", RestClient.class);
            new ApicurioProtobufSchemaRegistrar(client)
                    .register(EVENT_SCHEMA_GROUP_ID, SecurityEventProto.getDescriptor());
        }
    }
}
