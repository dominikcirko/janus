package janus.messaging.events.factory;

import jakarta.servlet.http.HttpServletRequest;
import janus.events.v1.RequestContext;
import org.springframework.http.HttpHeaders;

public final class RequestContextFactory {

    private static final int MAX_USER_AGENT_LENGTH = 512;

    public RequestContext create(HttpServletRequest request) {
        var context = RequestContext.newBuilder();
        var ipAddress = request.getRemoteAddr();
        if (ipAddress != null && !ipAddress.isBlank()) {
            context.setIpAddress(ipAddress);
        }
        var userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        if (userAgent != null && !userAgent.isBlank()) {
            context.setUserAgent(userAgent.substring(0, Math.min(userAgent.length(), MAX_USER_AGENT_LENGTH)));
        }
        return context.build();
    }
}
