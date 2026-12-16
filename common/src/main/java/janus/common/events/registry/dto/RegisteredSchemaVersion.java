package janus.common.events.registry.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RegisteredSchemaVersion(String version) {
}
