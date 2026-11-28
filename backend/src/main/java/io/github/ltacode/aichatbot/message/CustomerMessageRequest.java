package io.github.ltacode.aichatbot.message;

import java.util.UUID;
import java.util.regex.Pattern;

public record CustomerMessageRequest(UUID clientMessageId, String content) {
    // D03-03 counts Unicode scalar values in the decoded content.
    private static final int MAX_CONTENT_SCALARS = 4_000;
    private static final Pattern BLANK_CONTENT = Pattern.compile("\\p{IsWhite_Space}*");

    public CustomerMessageRequest {
        if (clientMessageId == null || content == null
                || content.codePointCount(0, content.length()) > MAX_CONTENT_SCALARS
                || BLANK_CONTENT.matcher(content).matches()
                || content.codePoints().anyMatch(cp -> cp == 0 || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE))) {
            throw new IllegalArgumentException("Invalid customer message input");
        }
    }

    @Override
    public String toString() {
        return "CustomerMessageRequest[clientMessageId=" + clientMessageId + "]";
    }
}
