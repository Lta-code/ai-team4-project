package io.github.ltacode.aichatbot.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class CustomerText {
    private static final int MAX_SCALARS = 4_000;
    private static final Pattern SPACES = Pattern.compile("\\p{IsWhite_Space}+");
    private static final String WORD = "[\\p{L}\\p{M}\\p{N}_]";

    private CustomerText() { }

    public static String normalize(String text) {
        return SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT))
                .replaceAll(" ").strip();
    }

    public static boolean valid(String text) {
        return text != null && !text.isEmpty() && text.length() <= MAX_SCALARS * 2
                && text.codePointCount(0, text.length()) <= MAX_SCALARS && !SPACES.matcher(text).matches()
                && text.codePoints().noneMatch(cp -> cp == 0 || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    public static boolean usableLiteral(String text) {
        return valid(text) && text.indexOf('{') < 0 && text.indexOf('}') < 0
                && !text.contains("<%") && !text.contains("%>")
                && text.codePoints().noneMatch(cp -> Character.isISOControl(cp)
                        && cp != '\t' && cp != '\r' && cp != '\n');
    }

    /** Wraps a trusted rule expression in Unicode word boundaries. */
    public static String bounded(String expression) {
        return "(?<!" + WORD + ")(?:" + expression + ")(?!" + WORD + ")";
    }
}
