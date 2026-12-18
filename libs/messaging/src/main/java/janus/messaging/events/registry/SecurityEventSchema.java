package janus.messaging.events.registry;

import janus.events.v1.SecurityEventProto;

public final class SecurityEventSchema {

    public static final String GROUP_ID = "janus.events";
    public static final String ARTIFACT_ID = SecurityEventProto.getDescriptor().getName();

    private SecurityEventSchema() {
    }
}
