package janus.auth.oauth2.authorization.adapter.in.web;

import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;

import java.io.Serializable;
import java.util.UUID;

record AuthorizationAttempt(UUID id, PendingAuthorization pendingAuthorization, UUID userId) implements Serializable {

    static final String SESSION_ATTRIBUTE = "janus.pendingAuthorization";
}
