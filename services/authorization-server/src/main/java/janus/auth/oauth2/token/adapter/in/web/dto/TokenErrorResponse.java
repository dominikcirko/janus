package janus.auth.oauth2.token.adapter.in.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TokenErrorResponse(String error, @JsonProperty("error_description") String errorDescription) {}
