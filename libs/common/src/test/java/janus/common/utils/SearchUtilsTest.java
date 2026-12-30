package janus.common.utils;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SearchUtilsTest {

    private static final String EMPTY = "";
    private static final String BLANK = " \t\n\u2003 ";
    private static final String PADDED_QUERY = " \u2003AlEx@EXAMPLE.Test\u2003 ";
    private static final String NORMALIZED_QUERY = "alex@example.test";
    private static final String CHARACTER = "a";
    private static final String PADDING = " \u2003 ";
    private static final String LOCALE_RESOURCE = "java.util.Locale.default";
    private static final String TURKISH = "tr-TR";
    private static final String CAPITAL_I_QUERY = " I ";
    private static final String LOWERCASE_I = "i";
    private static final String CAPITAL_I_VALUE = "IDENTITY";
    private static final String NAME_QUERY = "alex";
    private static final String NAME = "Alex Member";
    private static final String OTHER_NAME = "Blair";
    private static final String PERCENT = "%";
    private static final String UNDERSCORE = "_";
    private static final String REGEX = ".*";
    private static final String LITERAL_PERCENT_VALUE = "100% complete";
    private static final String LITERAL_UNDERSCORE_VALUE = "a_b";
    private static final String LITERAL_REGEX_VALUE = "a.*b";
    private static final String DECOY = "axb";
    private static final int MAX_LENGTH = 320;
    private static final int EXCESS_LENGTH = 321;
    private static final List<String> BLANK_QUERIES = Arrays.asList(null, EMPTY, BLANK);

    @ParameterizedTest
    @FieldSource("BLANK_QUERIES")
    void testWhenQueryAbsentOrBlank_thenKeepAllRowsIncludingNullProfileFields(String query) {
        var normalized = SearchUtils.normalizeQuery(query);

        assertEquals(EMPTY, normalized);
        assertTrue(SearchUtils.matches(normalized, null, null));
    }

    @Test
    void testWhenQueryMixedCaseWithUnicodePadding_thenStripAndNormalize() {
        assertEquals(NORMALIZED_QUERY, SearchUtils.normalizeQuery(PADDED_QUERY));
    }

    @Test
    void testWhenQueryAtMaximumLength_thenMeasureAfterStripping() {
        var query = CHARACTER.repeat(MAX_LENGTH);

        assertEquals(query, SearchUtils.normalizeQuery(PADDING + query + PADDING));
        assertThrows(InvalidRequestException.class, () -> SearchUtils.normalizeQuery(CHARACTER.repeat(EXCESS_LENGTH)));
    }

    @Test
    @ResourceLock(LOCALE_RESOURCE)
    void testWhenDefaultLocaleTurkish_thenNormalizeAndMatchUsingLocaleIndependentCaseRules() {
        var original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag(TURKISH));

            assertEquals(LOWERCASE_I, SearchUtils.normalizeQuery(CAPITAL_I_QUERY));
            assertTrue(SearchUtils.matches(LOWERCASE_I, CAPITAL_I_VALUE));
        } finally {
            Locale.setDefault(original);
        }
    }

    @ParameterizedTest
    @MethodSource("matchingCases")
    void testWhenMatchingFields_thenUseLiteralCaseInsensitiveSubstringMatching(
            String query, String[] fields, boolean expected) {
        assertEquals(expected, SearchUtils.matches(query, fields));
    }

    private static Stream<Arguments> matchingCases() {
        return Stream.of(Arguments.of(NAME_QUERY, new String[]{null, NAME}, true),
                Arguments.of(NAME_QUERY, new String[]{null, OTHER_NAME}, false),
                Arguments.of(NAME_QUERY, new String[]{null, null}, false),
                Arguments.of(PERCENT, new String[]{LITERAL_PERCENT_VALUE}, true),
                Arguments.of(PERCENT, new String[]{DECOY}, false),
                Arguments.of(UNDERSCORE, new String[]{LITERAL_UNDERSCORE_VALUE}, true),
                Arguments.of(UNDERSCORE, new String[]{DECOY}, false),
                Arguments.of(REGEX, new String[]{LITERAL_REGEX_VALUE}, true),
                Arguments.of(REGEX, new String[]{DECOY}, false));
    }
}
