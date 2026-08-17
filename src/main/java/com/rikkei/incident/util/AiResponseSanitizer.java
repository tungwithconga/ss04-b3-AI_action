package com.rikkei.incident.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AiResponseSanitizer {

    private static final Pattern MARKDOWN_JSON_BLOCK = Pattern.compile(
            "(?is)^\\s*```(?:json)?\\s*(.*?)\\s*```\\s*$"
    );

    private AiResponseSanitizer() {
    }

    public static String sanitize(String rawResponse) {
        if (rawResponse == null) {
            return null;
        }

        String trimmed = rawResponse.trim();
        Matcher matcher = MARKDOWN_JSON_BLOCK.matcher(trimmed);

        if (matcher.matches()) {
            return matcher.group(1).trim();
        }

        return trimmed;
    }
}
