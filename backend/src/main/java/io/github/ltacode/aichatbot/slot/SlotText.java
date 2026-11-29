package io.github.ltacode.aichatbot.slot;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class SlotText {
    static final int MAX_SCALARS = 4_000;
    private static final Pattern SPACES = Pattern.compile("\\p{IsWhite_Space}+");
    private static final String WORD = "[\\p{L}\\p{M}\\p{N}_]";
    private static final Pattern NEGATED_OR_ALTERNATIVE = Pattern.compile("(?<!" + WORD + ")(?:"
            + "(?:không(?: (?:muốn|thích|dùng|lấy|chọn|phải|cần|có))?|trừ|ngoại trừ)"
            + "(?: (?:màu|loại|kết nối|sku)(?: *[:=])?)?|hoặc|hay) $");
    private static final Pattern ALTERNATIVE_FOLLOWS = Pattern.compile("^ *(?:hoặc|hay)(?!" + WORD + ")");

    private SlotText() { }

    static String normalize(String text) {
        return SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT))
                .replaceAll(" ").strip();
    }

    static boolean valid(String text) {
        return text != null && text.length() <= MAX_SCALARS * 2
                && text.codePointCount(0, text.length()) <= MAX_SCALARS
                && !SPACES.matcher(text).matches() && !text.isEmpty()
                && text.codePoints().noneMatch(cp -> cp == 0 || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    static String bounded(String expression) {
        return "(?<!" + WORD + ")(?:" + expression + ")(?!" + WORD + ")";
    }

    static int nextMention(String text, String term, int from) {
        for (int at = text.indexOf(term, from); at >= 0; at = text.indexOf(term, at + 1)) {
            int end = at + term.length();
            if ((at == 0 || !word(text.codePointBefore(at)))
                    && (end == text.length() || !word(text.codePointAt(end)))) {
                return at;
            }
        }
        return -1;
    }

    static boolean qualified(String text, int start, int end) {
        String before = text.substring(Math.max(0, start - 48), start);
        String after = text.substring(end, Math.min(text.length(), end + 16));
        return NEGATED_OR_ALTERNATIVE.matcher(before).find() || ALTERNATIVE_FOLLOWS.matcher(after).find();
    }

    private static boolean word(int cp) {
        return Character.isLetterOrDigit(cp) || cp == '_'
                || switch (Character.getType(cp)) {
                    case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK,
                            Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true;
                    default -> false;
                };
    }
}
