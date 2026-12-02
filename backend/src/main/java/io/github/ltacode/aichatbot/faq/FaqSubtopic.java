package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.regex.Pattern;

import static io.github.ltacode.aichatbot.intent.IntentCode.RETURN_POLICY;
import static io.github.ltacode.aichatbot.intent.IntentCode.SHIPPING_POLICY;

public enum FaqSubtopic {
    SHIPPING_FEE(SHIPPING_POLICY, "phí (?:ship|giao hàng|vận chuyển)|tiền (?:ship|giao hàng|vận chuyển)"
            + "|(?:giao hàng|vận chuyển) có (?:mất|tính) phí(?: không)?|miễn phí giao hàng|free ship|freeship"
            + "|phí và thời gian (?:giao hàng|vận chuyển)"),
    SHIPPING_TIME(SHIPPING_POLICY, "bao lâu (?:thì )?(?:nhận(?: được)? hàng|giao(?: hàng)?|hàng đến)"
            + "|(?:mất )?(?:mấy|bao nhiêu) ngày (?:thì )?(?:giao(?: hàng)?|nhận(?: được)? hàng)"
            + "|giao(?: hàng)? (?:(?:trong|mất) )?(?:bao lâu|mấy ngày|bao nhiêu ngày)"
            + "|thời (?:gian|lượng) (?:giao hàng|vận chuyển) (?:là )?(?:bao lâu|mấy ngày|bao nhiêu ngày)"
            + "|phí và thời gian (?:giao hàng|vận chuyển)|thời gian và phí (?:ship|giao hàng|vận chuyển)"),
    SHIPPING_SCHEDULE(SHIPPING_POLICY, "(?:chọn|đặt) (?:giờ|khung giờ) giao(?: hàng)?"
            + "|(?:những )?khung giờ giao(?: hàng)? nào"),
    SHIPPING_MULTIPLE_ITEMS(SHIPPING_POLICY, "giao (?:chung|cùng (?:một )?lần)|gộp đơn(?: giao chung)?"),
    RETURN_CONDITIONS(RETURN_POLICY, "điều kiện (?:đổi trả|đổi hàng|trả hàng|đổi hoặc trả sản phẩm)"
            + "|chính sách đổi trả|(?:có thể|có được|có cho|được) (?:đổi hoặc trả sản phẩm|đổi trả(?: hàng| sản phẩm)?"
            + "|trả sản phẩm|trả hàng|đổi sản phẩm|đổi hàng)(?: không)?"),
    INSPECT_ON_DELIVERY(RETURN_POLICY, "kiểm tra (?:(?:những )?gì )?khi nhận hàng|kiểm hàng khi nhận"
            + "|nhận hàng(?: điện tử)?(?: thì)? (?:cần|nên|phải) kiểm tra(?: (?:những )?gì)?"),
    MISSING_ACCESSORY(RETURN_POLICY, "thiếu phụ kiện|hộp không có phụ kiện"),
    EXCHANGE_WRONG_VARIANT(RETURN_POLICY, "nhận (?:nhầm|sai) (?:màu|phiên bản|cấu hình)"
            + "(?: hoặc (?:cấu hình|màu|phiên bản))?");

    private final IntentCode legacyIntent;
    private final Pattern phrases;

    FaqSubtopic(IntentCode legacyIntent, String phrases) {
        this.legacyIntent = legacyIntent;
        this.phrases = Pattern.compile(CustomerText.bounded(phrases));
    }

    public IntentCode legacyIntent() {
        return legacyIntent;
    }

    Pattern phrases() {
        return phrases;
    }
}
