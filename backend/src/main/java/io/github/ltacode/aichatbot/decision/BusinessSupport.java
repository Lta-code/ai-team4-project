package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.faq.*;
import io.github.ltacode.aichatbot.faq.FaqMatchingService.BusinessTopic;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.ProductLookupService;
import io.github.ltacode.aichatbot.message.BotResponseMetadata.QuickReply;
import java.util.*;
import java.util.regex.Pattern;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;

/** Exact small-talk and scoped policy grammar; no new model, memory or business policy. */
final class BusinessSupport {
    private final ProductLookupService products;
    private final FaqMatchingService faqs;
    BusinessSupport(ProductLookupService products,FaqMatchingService faqs) {this.products=products;this.faqs=faqs;}
    Optional<DecisionResult> decide(String input,MlAnalysis raw) {
        String t=SafetyOverrideRules.unquotedText(input);
        if(t.matches("(?:cảm ơn(?: (?:bạn|shop))?(?: nhé| nha| ạ)?|thanks|thank you)[.! ]*"))
            return answer(raw,"Dạ, rất vui được hỗ trợ bạn ạ!");
        if(t.matches("(?:tạm biệt(?: và hẹn gặp lại)?|bye|hẹn gặp lại)(?: (?:shop|bạn))?[.! ]*"))
            return answer(raw,"Dạ, hẹn gặp lại bạn tại ATELIER 4 nhé!");
        if(t.matches("(?:bạn làm được gì|bạn có thể giúp tôi những gì|bạn có thể giúp gì|shop hỗ trợ gì)[?!. ]*")) {
            return Optional.of(actions(raw,"ATELIER 4 có thể tìm sản phẩm theo loại/giá/màu/size, tra thông tin và tồn kho, tư vấn size tham khảo cho áo thun/polo/sơ mi, so sánh hai sản phẩm, gợi ý thay thế có điều kiện, trả lời FAQ đã xác nhận và kết nối nhân viên. Shop chưa tự xử lý thanh toán, đổi trả hay theo dõi đơn cá nhân.",
                List.of(new QuickReply("Tìm áo thun","Tìm áo thun"),new QuickReply("So sánh hai mẫu","So sánh FP-001 và FP-002"),new QuickReply("Tư vấn size","Tôi cao 1m75 nặng 70kg mặc áo thun size gì?"))));
        }
        var discovery=Pattern.compile("(?:shop|cửa hàng)(?: có)? (?:bán|có)(?: những)? "
                + "(?:gì|danh mục nào|loại (?<clothes>áo và quần|quần và áo|quần áo|áo quần|áo|quần) nào|loại sản phẩm nào)[?!. ]*").matcher(t);
        if(discovery.matches()) {
            String group=discovery.group("clothes");
            boolean shirts=group!=null && group.contains("áo");
            boolean pants=group!=null && group.contains("quần");
            var categories=products.fashionCategories().stream()
                .filter(c->!shirts && !pants || shirts && (c.startsWith("ao_") || c.equals("hoodie"))
                        || pants && c.startsWith("quan_")).distinct().toList();
            return answer(raw,categories.isEmpty()?"Dạ, shop chưa xác minh được danh mục phù hợp trong catalog đang hoạt động."
                :"Các danh mục đang có trong catalog: "+String.join(", ",categories.stream().map(BusinessSupport::categoryLabel).toList())+".");
        }
        // Product facts, comparisons and measured size requests keep their existing paths.
        if(ProductAdvisory.has(t,"fp-[0-9]{3}|giá|so sánh|chất liệu") || BodyMeasurements.requested(t)) return Optional.empty();
        if(t.matches("(?:tư vấn|gợi ý|chọn)(?: cho (?:tôi|mình|em))? (?:một |1 )?(?:cái )?áo[?!. ]*")
                || t.matches("size [a-z0-9]{1,8}[?!. ]*"))
            return answer(raw,"Dạ, bạn muốn tìm loại trang phục hoặc mã sản phẩm nào? Bạn có thể nêu thêm ngân sách, màu và size cần tìm nhé.");
        // Remove only an explicit refusal of human support, never general negation of policy.
        String policy=t.replaceAll("tôi không (?:muốn|cần) gặp nhân viên[,. ]*", "");
        if(ProductAdvisory.has(policy,"không cần đổi|không muốn đổi|không hỏi|đừng|giả sử")) return Optional.empty();
        var topics=new ArrayList<String>();
        if(ProductAdvisory.has(policy,"phí ship|tiền ship|phí vận chuyển|tiền vận chuyển|phí giao hàng")) topics.add("FEE");
        if(ProductAdvisory.has(policy,"freeship|free ship|miễn phí giao hàng")) topics.add("FREE");
        if(ProductAdvisory.has(policy,"giao hàng bao lâu|giao bao lâu|ship mất mấy ngày|ship mất bao lâu|bao giờ nhận được hàng|giao hàng trong mấy ngày|giao hàng mất mấy ngày")) topics.add("TIME");
        if(ProductAdvisory.has(policy,"đổi size|đổi hàng|đổi sản phẩm|đổi trả|mặc không vừa")) topics.add("EXCHANGE");
        if(ProductAdvisory.has(policy,"kiểm hàng|xem hàng trước khi nhận|kiểm tra hàng trước khi nhận")) topics.add("INSPECT");
        if(ProductAdvisory.has(policy,"cod|nhận hàng rồi trả tiền")) topics.add("COD");
        else if(ProductAdvisory.has(policy,"thanh toán|phương thức trả tiền")) topics.add("PAYMENT");
        if(ProductAdvisory.has(policy,"liên hệ shop|liên hệ hỗ trợ|số điện thoại shop")) topics.add("CONTACT");
        if(topics.size()>1) return answer(raw,"Dạ, bạn muốn hỏi nội dung nào trước: vận chuyển, thanh toán hay đổi sản phẩm?");
        if(topics.isEmpty()) return Optional.empty();
        var topic=topics.getFirst();
        if(topic.equals("EXCHANGE")||topic.equals("FEE")||topic.equals("TIME")) {
            Intent intent=topic.equals("EXCHANGE")?Intent.RETURN_REFUND:Intent.SHIPPING_INFO;
            String canonical=switch(topic) {case "EXCHANGE"->"Điều kiện đổi hàng là gì?";case "FEE"->"Phí giao hàng bao nhiêu?";default->"Giao hàng bao lâu?";};
            var match=faqs.match(canonical,intent);
            if(match.outcome()==FaqMatchResult.Outcome.MATCHED) {
                var checked=DecisionEngine.verifiedFaq(intent,new DecisionResult.FaqEvidence(match));
                return Optional.of(new DecisionResult(checked.decision(),checked.reasonCode(),raw.intent(),checked.evidence(),intent));
            }
            if(match.outcome()==FaqMatchResult.Outcome.DATABASE_FAILURE) return Optional.of(dbFailure(raw));
            return unknown(raw);
        }
        BusinessTopic key=switch(topic) {case "FREE"->BusinessTopic.FREE_SHIPPING;case "COD"->BusinessTopic.COD;
            case "INSPECT"->BusinessTopic.INSPECTION_PERMISSION;case "PAYMENT"->BusinessTopic.PAYMENT_METHODS;default->BusinessTopic.CONTACT_SUPPORT;};
        var p=faqs.businessPolicy(key);
        if(p.outcome()==FaqMatchResult.Outcome.DATABASE_FAILURE) return Optional.of(dbFailure(raw));
        return p.outcome()==FaqMatchResult.Outcome.MATCHED ? answer(raw,p.answer()) : unknown(raw);
    }
    private static Optional<DecisionResult> unknown(MlAnalysis raw) {
        return answer(raw,"Dạ, shop chưa có thông tin chính sách đã được xác nhận cho nội dung này. Bạn có thể chọn gặp nhân viên để được hỗ trợ; shop chưa thể cam kết thêm điều kiện hoặc mức phí.");
    }
    private static Optional<DecisionResult> answer(MlAnalysis raw,String text) {return Optional.of(actions(raw,text,List.of()));}
    private static DecisionResult actions(MlAnalysis raw,String text,List<QuickReply> actions) {
        return new DecisionResult(AUTO_REPLY,DecisionResult.ReasonCode.VERIFIED_ADVISORY,raw.intent(),new DecisionResult.AdvisoryEvidence(text,List.of(),actions));
    }
    private static DecisionResult dbFailure(MlAnalysis raw) {return new DecisionResult(HANDOFF,DecisionResult.ReasonCode.DATABASE_FAILURE,raw.intent(),null);}
    private static String categoryLabel(String c) {
        return Map.of("ao_thun","áo thun","ao_polo","áo polo","ao_so_mi","áo sơ mi","ao_khoac","áo khoác","quan_jeans","quần jeans","quan_kaki","quần kaki","quan_short","quần short","vay","váy","do_the_thao","đồ thể thao","hoodie","hoodie").getOrDefault(c,c);
    }
}
