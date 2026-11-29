package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.faq.FaqMatchResult.Outcome;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class FaqPhraseRules {
    private static final String WORD = "[\\p{L}\\p{M}\\p{N}_]";
    private static final Pattern PERSONAL_CASE = rule(
            "(?:đơn(?: hàng)?|kiện hàng|gói hàng|giao dịch|khoản hoàn tiền|tiền hoàn)"
            + " của (?:tôi|mình|em|anh|chị|tớ|con|khách)"
            + "|(?:đơn(?: hàng)?|kiện hàng|gói hàng) (?:đang ở đâu|đang giao tới đâu|đã giao chưa)"
            + "|chưa (?:được )?(?:hoàn tiền|nhận được tiền hoàn|giao hàng)"
            + "|(?:đơn(?: hàng)?|mã đơn(?: hàng)?|mã vận đơn|số vận đơn) *(?:[:#] *)?[a-z]{0,8}[0-9][a-z0-9-]{0,39}"
            + "|(?:hoàn tiền|trả tiền lại) cho (?:tôi|mình|em|anh|chị|tớ)");
    private static final Pattern UNRESOLVED_CONTEXT = rule(
            "(?:đơn(?: hàng)?|kiện hàng|gói hàng|giao dịch|khoản hoàn tiền) (?:này|đó|kia)"
            + "|khiếu nại|phàn nàn|tranh chấp|lừa đảo|gặp (?:nhân viên|người thật)");
    private static final Pattern UNSUPPORTED_SHIPPING = rule(
            "theo dõi (?:đơn(?: hàng)?|kiện hàng)|tra cứu (?:mã |số )?vận đơn|đổi địa chỉ (?:giao|nhận) hàng"
            + "|(?:mã|số) vận đơn|(?:giao|vận chuyển) (?:quốc tế|ra nước ngoài)|giao ngoài giờ");
    private static final Pattern UNSUPPORTED_RETURN = rule(
            "hoàn tiền|hoàn lại tiền|trả lại tiền|refund"
            + "|(?:thời hạn|thời gian) (?:đổi trả|trả hàng|đổi hàng)"
            + "|(?:đổi trả|trả hàng|đổi hàng) (?:trong|sau) (?:bao lâu|bao nhiêu ngày|mấy ngày|[0-9]{1,4} ngày)"
            + "|(?:quy trình|thủ tục|cách) (?:đổi trả|đổi hàng|trả hàng)");
    private static final Pattern SCOPED_PREFIX = Pattern.compile("(?<!" + WORD + ")(?:"
            + "không(?: (?:hỏi|cần|muốn|phải)(?: (?:hỏi|biết|xem))?)?|đừng(?: hỏi)?|bỏ qua|ngoại trừ|trừ"
            + "|hoặc|hay)(?: (?:về|mục))?(?: *[:,])? $");
    private static final Pattern ALTERNATIVE_SUFFIX = Pattern.compile("^ *(?:, *)?(?:hoặc|hay)(?!" + WORD + ")");
    private static final List<FaqSubtopic> TOPICS = List.of(FaqSubtopic.values());

    private FaqPhraseRules() { }

    static Outcome blockedContext(String normalized) {
        if (PERSONAL_CASE.matcher(normalized).find()) {
            return Outcome.PERSONAL_CASE;
        }
        return UNRESOLVED_CONTEXT.matcher(normalized).find() ? Outcome.UNRESOLVED_CONTEXT : null;
    }

    static Resolution resolve(IntentCode intent, String text) {
        var candidates = new ArrayList<FaqSubtopic>();
        boolean scoped = false;
        boolean crossFamily = false;
        for (FaqSubtopic topic : TOPICS) {
            var matcher = topic.phrases().matcher(text);
            if (!matcher.find()) {
                continue;
            }
            if (topic.legacyIntent() != intent) {
                crossFamily = true;
                continue;
            }
            candidates.add(topic);
            do {
                if (unclearScope(text, matcher.start(), matcher.end())) {
                    scoped = true;
                    break;
                }
            } while (matcher.find());
        }

        Pattern unsupported = intent == IntentCode.SHIPPING_POLICY ? UNSUPPORTED_SHIPPING : UNSUPPORTED_RETURN;
        Outcome blocked = null;
        if (scoped || crossFamily && !candidates.isEmpty()) {
            blocked = Outcome.AMBIGUOUS_SUBTOPIC;
        } else if (candidates.size() > 1) {
            blocked = Outcome.MULTIPLE_TOPICS;
        } else if (unsupported.matcher(text).find()) {
            blocked = Outcome.UNSUPPORTED_SUBTOPIC;
        } else if (candidates.isEmpty()) {
            blocked = Outcome.SUBTOPIC_NOT_RECOGNIZED;
        }
        return new Resolution(List.copyOf(candidates), blocked);
    }

    private static boolean unclearScope(String text, int start, int end) {
        var before = SCOPED_PREFIX.matcher(text).region(Math.max(0, start - 48), start).useTransparentBounds(true);
        var after = ALTERNATIVE_SUFFIX.matcher(text).region(end, text.length());
        return before.find() || after.lookingAt();
    }

    private static Pattern rule(String expression) {
        return Pattern.compile(CustomerText.bounded(expression));
    }

    record Resolution(List<FaqSubtopic> candidates, Outcome blocked) { }
}
