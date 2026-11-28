package janus.auth.oauth2.common;

import java.net.URI;
import java.net.URLDecoder;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;

public final class RedirectUriParameters {

    private static final int PARAM_NAME_VALUE_PAIR = 2;

    private static final Set<String> RESPONSE_PARAMETERS =
            Set.of("code", "state", "error", "error_description", "error_uri");

    private RedirectUriParameters() {}

    /**
     * Detects callback query parameters that conflict with Janus authorization responses.
     * Parameter names are form-decoded before comparison to recognize encoded names.
     *
     * <p>For opaque URIs, the query is extracted from the scheme-specific part because
     * {@link URI#getRawQuery()} returns {@code null}.</p>
     *
     * @return {@code true} if the callback contains a reserved response parameter
     */
    public static boolean containsResponseParameter(URI redirectUri) {
        String query = redirectUri.getRawQuery();
        // if the query is opaque, manually extract query string from it
        if (redirectUri.isOpaque()) {
            String schemeSpecificPart = redirectUri.getRawSchemeSpecificPart();
            int queryStart = schemeSpecificPart.indexOf('?');
            if (queryStart >= 0) {
                query = schemeSpecificPart.substring(queryStart + 1);
            }
        }
        if (query == null) {
            return false;
        }

        for (String parameter : query.split("&")) {
            String[] parameterParts = parameter.split("=", PARAM_NAME_VALUE_PAIR);
            String encodedName = parameterParts[0];
            // decode parameter names so encoded and plain versions match the same reserved parameter.
            String decodedName = URLDecoder.decode(encodedName, UTF_8);
            if (RESPONSE_PARAMETERS.contains(decodedName)) {
                return true;
            }
        }
        return false;
    }
}
