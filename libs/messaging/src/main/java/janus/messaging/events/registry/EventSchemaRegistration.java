package janus.messaging.events.registry;

import janus.messaging.config.events.SchemaRegistryClientConfig;
import janus.events.v1.SecurityEventProto;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.web.client.RestClient;

public final class EventSchemaRegistration {

    private EventSchemaRegistration() {
    }

    public static void register() {
        try (var context = new AnnotationConfigApplicationContext(SchemaRegistryClientConfig.class)) {
            var client = context.getBean("schemaRegistryRestClient", RestClient.class);
            new ApicurioProtobufSchemaRegistrar(client)
                    .register(SecurityEventSchema.GROUP_ID, SecurityEventProto.getDescriptor());
        }
    }
}
