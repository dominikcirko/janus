package janus.auth.oauth2.authorization.adapter.in.web;

import java.net.URI;
import java.net.URLEncoder;
import java.util.Map;
import java.util.StringJoiner;

import static java.nio.charset.StandardCharsets.UTF_8;

final class AuthorizationRedirectUri {

    private AuthorizationRedirectUri() {}

    static URI appendParameters(URI redirectUri, Map<String, String> parameters) {
        String callback = redirectUri.toASCIIString();
        var location = new StringBuilder(callback);
        int queryStart = callback.indexOf('?');
        if (queryStart < 0) {
            location.append('?');
        } else if (queryStart < callback.length() - 1) {
            location.append('&');
        }

        var query = new StringJoiner("&");
        parameters.forEach((name, value) -> query.add(name + "=" + URLEncoder.encode(value, UTF_8)));
        return URI.create(location.append(query).toString());
    }
}
