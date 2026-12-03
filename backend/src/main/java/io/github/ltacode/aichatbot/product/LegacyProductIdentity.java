package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Only database-verified unique mappings may translate a legacy source identifier. */
public final class LegacyProductIdentity {
    private static final Pattern LEGACY = Pattern.compile(CustomerText.bounded("p[0-9]{3}"), Pattern.CASE_INSENSITIVE);
    private LegacyProductIdentity() { }

    public static List<String> tokens(String text) {
        return LEGACY.matcher(text).results().map(m -> m.group().toUpperCase(java.util.Locale.ROOT)).distinct().toList();
    }

    public static String translate(String text, Map<String, List<String>> verified) {
        return LEGACY.matcher(text).replaceAll(match -> {
            var candidates = verified.getOrDefault(match.group().toUpperCase(java.util.Locale.ROOT), List.of());
            if (candidates.size() != 1 || !io.github.ltacode.aichatbot.slot.FashionCriteria.isSku(candidates.getFirst())) {
                throw new IllegalArgumentException("Unverified or ambiguous legacy product identity");
            }
            return candidates.getFirst();
        });
    }
}
