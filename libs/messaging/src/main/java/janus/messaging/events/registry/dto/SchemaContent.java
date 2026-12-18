package janus.messaging.events.registry.dto;

import java.util.List;

public record SchemaContent(String content, String contentType, List<SchemaReference> references) {
}
