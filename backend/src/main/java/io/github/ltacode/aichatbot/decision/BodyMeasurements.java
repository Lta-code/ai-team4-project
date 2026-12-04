package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.text.CustomerText;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Explicit units or labelled measurements only. No bare number / SKU / price inference. */
record BodyMeasurements(BigDecimal heightCm, BigDecimal weightKg, boolean invalid, String remaining) {
    private static final String NUMBER = "([+-]?[0-9]+(?:[.,][0-9]+)?)";
    private static final Pattern HEIGHT = Pattern.compile(CustomerText.bounded(
            "([+-]?[0-9]+)m *([0-9]{1,2})|" + NUMBER + " *(cm|m)"));
    private static final Pattern WEIGHT = Pattern.compile(CustomerText.bounded(NUMBER + " *(kg|cân)"));
    private static final Pattern LABEL_HEIGHT = Pattern.compile(CustomerText.bounded("(?:cao|chiều cao) *" + NUMBER));
    private static final Pattern LABEL_WEIGHT = Pattern.compile(CustomerText.bounded("(?:nặng|cân nặng) *" + NUMBER));

    static boolean requested(String text) {
        return Pattern.compile(CustomerText.bounded("cao|chiều cao|nặng|cân nặng|[0-9]+ *(?:cm|kg|cân)|[0-9]+m[0-9]+|[0-9]+[.,][0-9]+m"))
                .matcher(text).find();
    }

    static BodyMeasurements read(String text) {
        var heights = new ArrayList<BigDecimal>();
        var weights = new ArrayList<BigDecimal>();
        var rest = new StringBuilder(text);
        var h = HEIGHT.matcher(text);
        while (h.find()) {
            var cm = h.group(1) != null
                    ? number(h.group(1)).multiply(new BigDecimal("100")).add(number(h.group(2)))
                    : number(h.group(3)).multiply(h.group(4).equals("m") ? new BigDecimal("100") : BigDecimal.ONE);
            heights.add(cm); blank(rest, h.start(), h.end());
        }
        var w = WEIGHT.matcher(text);
        while (w.find()) { weights.add(number(w.group(1))); blank(rest, w.start(), w.end()); }
        labelled(rest, LABEL_HEIGHT, heights);
        labelled(rest, LABEL_WEIGHT, weights);
        boolean invalid = heights.size() > 1 || weights.size() > 1
                || heights.stream().anyMatch(v -> v.compareTo(new BigDecimal("100")) < 0 || v.compareTo(new BigDecimal("220")) > 0)
                || weights.stream().anyMatch(v -> v.compareTo(new BigDecimal("20")) < 0 || v.compareTo(new BigDecimal("150")) > 0)
                || Pattern.compile(CustomerText.bounded("feet|inch|lbs|pound|khoảng|tầm|hoặc|giả sử")).matcher(text).find()
                || heights.stream().anyMatch(v -> v.scale() > 2) || weights.stream().anyMatch(v -> v.scale() > 2);
        return new BodyMeasurements(first(heights), first(weights), invalid, rest.toString());
    }
    private static void labelled(StringBuilder rest, Pattern p, List<BigDecimal> values) {
        var m = p.matcher(rest.toString());
        while (m.find()) { values.add(number(m.group(1))); blank(rest, m.start(), m.end()); }
    }
    private static BigDecimal number(String s) { return new BigDecimal(s.replace(',', '.')).stripTrailingZeros(); }
    private static BigDecimal first(List<BigDecimal> list) { return list.isEmpty() ? null : list.getFirst(); }
    private static void blank(StringBuilder s, int from, int to) { for (int i=from;i<to;i++) s.setCharAt(i,' '); }
}
