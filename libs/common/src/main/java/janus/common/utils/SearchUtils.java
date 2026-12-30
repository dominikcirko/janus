package janus.common.utils;

import janus.common.exceptionhandler.exception.InvalidRequestException;

import java.util.Locale;

public final class SearchUtils {

    private static final int MAX_QUERY_LENGTH = 320;

    private SearchUtils() {
    }

    public static String normalizeQuery(String query) {
        if (query == null || query.isBlank()) {
            return "";
        }
        var normalized = query.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > MAX_QUERY_LENGTH) {
            throw new InvalidRequestException("Account search must not exceed " + MAX_QUERY_LENGTH + " characters");
        }
        return normalized;
    }

    public static boolean matches(String query, String... values) {
        if (query.isEmpty()) {
            return true;
        }
        for (var value : values) {
            if (value != null && value.toLowerCase(Locale.ROOT).contains(query)) {
                return true;
            }
        }
        return false;
    }
}
