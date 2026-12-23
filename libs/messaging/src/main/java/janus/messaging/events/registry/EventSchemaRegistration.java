package janus.messaging.events.registry;

import janus.events.v1.SecurityEventProto;
import org.springframework.web.client.RestClient;

public final class EventSchemaRegistration {

    private EventSchemaRegistration() {
    }

    public static void register(RestClient client) {
        new ApicurioProtobufSchemaRegistrar(client)
                .register(SecurityEventSchema.GROUP_ID, SecurityEventProto.getDescriptor());
    }
}
