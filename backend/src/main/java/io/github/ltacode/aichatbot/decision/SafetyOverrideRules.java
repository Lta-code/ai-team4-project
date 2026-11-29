package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.regex.Pattern;

public final class SafetyOverrideRules {
    private static final String PRONOUN = "(?:tôi|mình|em|anh|chị|tớ)";
    private static final String PERSON = "(?:nhân viên|người thật|tư vấn viên)";
    private static final Pattern HUMAN = rule(
            "(?:cho(?: " + PRONOUN + ")?|muốn|cần) (?:gặp|nói chuyện với) " + PERSON
            + "|(?:chuyển|kết nối) " + PRONOUN + " (?:sang|qua|với|đến) " + PERSON);
    private static final Pattern COMPLAINT = rule("khiếu nại|phàn nàn|tranh chấp|lừa đảo");
    private static final Pattern PERSONAL = rule(
            "(?:đơn(?: hàng)?|kiện hàng|gói hàng|giao dịch|thanh toán|khoản(?: thanh toán| hoàn tiền)|tiền hoàn)"
            + " của " + PRONOUN
            + "|(?:đơn(?: hàng)?|kiện hàng|gói hàng) (?:đang ở đâu|đến đâu|đã giao chưa|đang giao tới đâu)"
            + "|(?:đơn(?: hàng)?|mã đơn(?: hàng)?|mã vận đơn|số vận đơn) *(?:[:#] *)?[a-z]{0,8}[0-9][a-z0-9-]{0,39}"
            + "|chưa (?:được )?(?:hoàn tiền|nhận được tiền hoàn|giao hàng)"
            + "|(?:hoàn tiền|trả tiền lại) cho " + PRONOUN
            + "|(?:tôi|mình|em) (?:đã thanh toán|bị trừ tiền) (?:thành công chưa|rồi chưa|chưa)");
    private static final Pattern NEGATION = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}_])"
            + "(?:không(?: (?:muốn|cần|hỏi|phải|có nhu cầu))?|đừng|bỏ qua|khỏi)(?: *[:,])? $");

    private SafetyOverrideRules() { }

    public static boolean explicitlyRequestsHuman(String text) {
        return CustomerText.valid(text) && unnegated(HUMAN, unquotedText(text));
    }

    static ReasonCode detect(String normalizedText, Intent intent) {
        if (unnegated(HUMAN, normalizedText)) {
            return ReasonCode.HUMAN_SUPPORT_REQUESTED;
        }
        if (intent == Intent.COMPLAINT || unnegated(COMPLAINT, normalizedText)) {
            return ReasonCode.COMPLAINT_DETECTED;
        }
        return unnegated(PERSONAL, normalizedText) ? ReasonCode.PERSONAL_CASE : null;
    }

    static String unquotedText(String text) {
        var visible = new StringBuilder(text.length());
        for (int offset = 0; offset < text.length(); offset++) {
            char current = text.charAt(offset);
            char closing = switch (current) {
                case '"' -> '"';
                case '“' -> '”';
                case '‘' -> '’';
                case '«' -> '»';
                case '\'' -> offset == 0 || !Character.isLetterOrDigit(text.codePointBefore(offset)) ? '\'' : 0;
                default -> 0;
            };
            int end = closing == 0 ? -1 : text.indexOf(closing, offset + 1);
            if (end >= 0) {
                visible.append('\ufffc');
                offset = end;
            } else {
                visible.append(current);
            }
        }
        return CustomerText.normalize(visible.toString());
    }

    private static boolean unnegated(Pattern phrases, String text) {
        var hit = phrases.matcher(text);
        while (hit.find()) {
            var prefix = NEGATION.matcher(text).region(Math.max(0, hit.start() - 48), hit.start())
                    .useTransparentBounds(true);
            if (!prefix.find()) {
                return true;
            }
        }
        return false;
    }

    private static Pattern rule(String phrases) {
        return Pattern.compile(CustomerText.bounded(phrases));
    }
}
