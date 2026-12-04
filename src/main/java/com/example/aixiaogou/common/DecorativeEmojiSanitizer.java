package com.example.aixiaogou.common;

import java.util.regex.Pattern;

/**
 * Removes decorative emoji from user-facing AI text without changing business data.
 */
public final class DecorativeEmojiSanitizer {

    private static final Pattern DECORATIVE_EMOJI = Pattern.compile(
            "(?:[\\x{1F000}-\\x{1FAFF}\\x{2300}-\\x{23FF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}]"
                    + "|[\\uFE0F\\u20E3])"
                    + "(?:[\\uFE0F\\u20E3\\x{1F3FB}-\\x{1F3FF}]"
                    + "|\\u200D(?:[\\x{1F000}-\\x{1FAFF}\\x{2300}-\\x{23FF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}]))*"
                    + "|\\u200D");

    private DecorativeEmojiSanitizer() {
    }

    public static String clean(String text) {
        if (text == null || text.isEmpty()) return text;
        return DECORATIVE_EMOJI.matcher(text).replaceAll("");
    }
}
