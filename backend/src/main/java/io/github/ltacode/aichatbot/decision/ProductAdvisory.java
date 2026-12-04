package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.*;
import io.github.ltacode.aichatbot.slot.*;
import io.github.ltacode.aichatbot.message.BotResponseMetadata.QuickReply;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;

/** Narrow, deterministic business rules. Safety and valid inference are prerequisites in the provider. */
final class ProductAdvisory {
    private final ProductLookupService products;
    ProductAdvisory(ProductLookupService products) { this.products = products; }
    private static final Set<String> SIZE_CATEGORIES = Set.of("ao_thun", "ao_polo", "ao_so_mi");
    private static final BigDecimal NEAR_BUDGET_RATIO = new BigDecimal("0.20");
    private static final BigDecimal NEAR_BUDGET_VND = new BigDecimal("100000");
    private static final Pattern SKU = Pattern.compile(CustomerText.bounded("fp-[0-9]{3}"));

    Optional<DecisionResult> explicit(String text, MlAnalysis raw) {
        String t = SafetyOverrideRules.unquotedText(text);
        // Do not consume unrelated business requests or negated/conditional product tasks.
        if (has(t,"tai nghe|điện thoại|laptop|đơn hàng|thanh toán|giao hàng|hoàn tiền|không cần so sánh|không muốn so sánh|giả sử")) return Optional.empty();
        if (BodyMeasurements.requested(t)) return Optional.of(size(t, raw));
        if (has(t,"so sánh") || SKU.matcher(t).results().count() >= 2 && has(t,"khác nhau|rẻ hơn|đắt hơn|tốt hơn|nhiều size|màu|size|chất liệu"))
            return Optional.of(compare(t, raw));
        return Optional.empty();
    }

    private DecisionResult size(String t, MlAnalysis raw) {
        var body = BodyMeasurements.read(t);
        if (body.invalid()) return reply(raw, true, "Dạ, bạn kiểm tra lại chiều cao và cân nặng nhé. Phạm vi hỗ trợ số đo demo là 100–220 cm và 20–150 kg; shop chưa đưa ra size với số liệu này.", List.of());
        if (body.heightCm() == null || body.weightKg() == null)
            return reply(raw, true, "Dạ, bạn cho shop biết thêm " + (body.heightCm()==null?"chiều cao (cm)":"cân nặng (kg)") + " và loại trang phục hoặc mã sản phẩm cần tư vấn nhé.",List.of());
        String query = body.remaining().replaceAll("(?:size|cỡ) (?:gì|nào)", " ")
                .replaceAll(CustomerText.bounded("cao|chiều cao|nặng|cân nặng"), " ");
        var resolved = resolve(query, raw, Intent.PRODUCT_RECOMMENDATION);
        if (resolved.outsideDomain()) return reply(raw,true,"Dạ, shop chỉ tư vấn size tham khảo cho các sản phẩm thời trang có bảng size đã xác minh.",List.of());
        var slots = resolved.slots();
        if (slots == null || slots.skus().isEmpty() && slots.productTerms().isEmpty() && slots.fashion().category() == null)
            return reply(raw,true,"Dạ, bạn muốn tư vấn size cho loại trang phục hoặc mã sản phẩm nào? Shop đã nhận chiều cao " + body.heightCm().toPlainString() + " cm và cân nặng " + body.weightKg().toPlainString() + " kg.",List.of());
        var lookup = products.lookup(slots.skus().isEmpty() && slots.productTerms().isEmpty() ? Intent.PRODUCT_RECOMMENDATION : Intent.PRODUCT_INFO, slots);
        if (lookup.outcome() == ProductLookupResult.Outcome.DATABASE_FAILURE) return failure(raw);
        if (!Set.of(ProductLookupResult.Outcome.RESOLVED, ProductLookupResult.Outcome.RECOMMENDATION_RESULTS).contains(lookup.outcome()))
            return reply(raw,true,"Dạ, bạn kiểm tra lại mã sản phẩm và điều kiện cần tư vấn. Shop chưa xác minh được đúng mẫu để tra bảng size.",List.of());
        var cards = new ArrayList<ProductFacts>();
        var lines = new ArrayList<String>();
        boolean supported = false;
        for (var p:lookup.products()) {
            if (!SIZE_CATEGORIES.contains(p.category()) || p.inventory().facts()==null) continue;
            supported = true;
            var sizes = p.inventory().facts().sizes().entrySet().stream()
                    .filter(e -> e.getValue().fits(body.heightCm(),body.weightKg())).map(Map.Entry::getKey).sorted().toList();
            if (sizes.isEmpty()) continue;
            StringBuilder line = new StringBuilder(p.sku()+": size tham khảo " + String.join(" hoặc ",sizes));
            if (sizes.size()>1) line.append("; nằm trên ranh giới hai size, bạn ưu tiên mặc gọn hay rộng?");
            for (String size:sizes) {
                var stock = p.inventory().stock(slots.fashion().color(),size);
                line.append("; ").append(slots.fashion().color()==null?size:slots.fashion().color()+" / "+size).append(": ")
                        .append(stock.quantity()==null?"chưa xác minh tồn kho":stock.quantity()==0?"hết hàng (0)":"còn "+stock.quantity());
            }
            lines.add(line.toString());
            cards.add(p);
            if (cards.size()==3) break;
        }
        String text = "Dạ, với chiều cao " + body.heightCm().toPlainString()+" cm, cân nặng "+body.weightKg().toPlainString()+" kg:\n";
        if (!supported) text += "Shop chưa hỗ trợ chart phù hợp cho loại trang phục này; bạn cung cấp số đo riêng của trang phục hoặc nhờ nhân viên tư vấn nhé.";
        else if (lines.isEmpty()) text += "Số đo chưa khớp bảng size của các mẫu đã xác minh. Shop không tự chọn size lớn hơn hoặc đổi sang size đang có; bạn có thể nhờ nhân viên đối chiếu thêm.";
        else text += String.join("\n",lines);
        text += "\nNguồn: bảng size tổng hợp theo từng mẫu trong catalog demo (SYNTHETIC_DEMO_GUIDELINE), chỉ mang tính tham khảo, không phải bảng chính thức của nhà sản xuất và không đảm bảo mặc vừa tuyệt đối.";
        return reply(raw,lines.isEmpty(),text,cards);
    }

    private DecisionResult compare(String t, MlAnalysis raw) {
        var occurrences=SKU.matcher(t).results().map(m->m.group()).toList();
        if (occurrences.size()>2) return reply(raw,true,"Dạ, shop hỗ trợ so sánh hai sản phẩm mỗi lần. Bạn chọn đúng hai mã nhé.",List.of());
        if (occurrences.size()==2 && occurrences.getFirst().equals(occurrences.getLast()))
            return reply(raw,true,"Dạ, đây là cùng một sản phẩm. Bạn chọn thêm mã khác để so sánh nhé.",List.of());
        var resolved=resolve(t.replaceAll("nhiều size hơn", "nhiều kích thước hơn"),raw,Intent.PRODUCT_COMPARISON);
        if (resolved.slots()==null || resolved.outsideDomain()) return reply(raw,true,"Dạ, bạn chọn hai sản phẩm thời trang có trong catalog để so sánh nhé.",List.of());
        var lookup=products.lookup(Intent.PRODUCT_COMPARISON,resolved.slots());
        if (lookup.outcome()==ProductLookupResult.Outcome.DATABASE_FAILURE) return failure(raw);
        if (lookup.outcome()!=ProductLookupResult.Outcome.RESOLVED || lookup.products().size()!=2 || lookup.truncated())
            return reply(raw,true,"Dạ, shop chưa xác minh đủ hai sản phẩm riêng biệt. Bạn cung cấp hai SKU cụ thể; kiểm tra lại mã không tồn tại hoặc tên có nhiều kết quả nhé.",List.of());
        var ps=lookup.products(); var a=ps.getFirst();var b=ps.getLast();
        var out=new StringBuilder("So sánh theo dữ liệu catalog đã xác minh:\n");
        for(var p:ps) {
            var f=p.inventory().facts();
            out.append(p.name()).append(" (").append(p.sku()).append(") | Danh mục: ").append(p.category())
                .append(" | Giới tính: ").append(detail(p,"gender_target"))
                .append(" | Giá: ").append(p.price()==null?"chưa xác minh":money(p.price()))
                .append(" | Chất liệu: ").append(detail(p,"material"))
                .append(" | Mô tả: ").append(detail(p,"description"))
                .append(" | Màu: ").append(f==null?"chưa xác minh":String.join(", ",f.colors().stream().sorted().toList()))
                .append(" | Size hỗ trợ: ").append(f==null?"chưa xác minh":String.join(", ",f.sizes().keySet().stream().sorted().toList()))
                .append(" | Tổng tồn: ").append(p.stockQty()==null?"chưa xác minh":p.stockQty()).append('\n');
            if(f!=null) out.append("Size còn hàng: ").append(String.join(", ", f.sizes().keySet().stream().sorted()
                    .filter(s-> {var q=p.inventory().stock(null,s).quantity();return q!=null&&q>0;}).toList())).append('\n');
            if (resolved.slots().fashion().color()!=null || resolved.slots().fashion().size()!=null) {
                var fc=resolved.slots().fashion(); var q=p.inventory().stock(fc.color(),fc.size()).quantity();
                out.append("Tồn theo lựa chọn ").append(Objects.toString(fc.color(),"mọi màu")).append(" / ")
                    .append(Objects.toString(fc.size(),"mọi size")).append(": ").append(q==null?"chưa xác minh":q).append('\n');
            }
        }
        if(a.price()!=null && b.price()!=null) {
            int c=a.price().compareTo(b.price());
            if(c==0) out.append("Hai sản phẩm bằng giá.\n");
            else out.append(c<0?a.sku():b.sku()).append(" rẻ hơn ").append(c<0?b.sku():a.sku())
                    .append(" ").append(money(a.price().subtract(b.price()).abs())).append(".\n");
        } else out.append("Chưa có đủ hai giá để tính chênh lệch.\n");
        var af=a.inventory().facts();var bf=b.inventory().facts();
        if(af!=null && bf!=null) {
            var common=new TreeSet<>(af.colors());common.retainAll(bf.colors());
            var onlyA=new TreeSet<>(af.colors());onlyA.removeAll(bf.colors());
            var onlyB=new TreeSet<>(bf.colors());onlyB.removeAll(af.colors());
            out.append("Màu chung: ").append(common.isEmpty()?"không có":String.join(", ",common))
                .append("; chỉ ").append(a.sku()).append(": ").append(onlyA.isEmpty()?"không có":String.join(", ",onlyA))
                .append("; chỉ ").append(b.sku()).append(": ").append(onlyB.isEmpty()?"không có":String.join(", ",onlyB))
                .append(". Số size hỗ trợ: ").append(a.sku()).append(" = ").append(af.sizes().size())
                .append(", ").append(b.sku()).append(" = ").append(bf.sizes().size()).append(".\n");
        }
        if(has(t,"tốt hơn|đẹp hơn|bền hơn")) out.append("Shop chưa có dữ liệu để kết luận chất lượng nào tốt hơn. Bạn ưu tiên giá, chất liệu hay kiểu dáng?");
        return reply(raw,false,out.toString(),ps);
    }

    Optional<DecisionResult> alternative(String text, MlAnalysis.Intent raw, SlotExtractionResult slots, ProductLookupResult exact) {
        var f=slots.fashion();String t=SafetyOverrideRules.unquotedText(text);
        if(exact.outcome()!=ProductLookupResult.Outcome.NOT_FOUND || !exact.references().isEmpty()
                || !slots.issues().isEmpty() || !slots.unresolved().isEmpty() || f.category()==null || f.fitRequested()
                || !slots.skus().isEmpty() || !slots.productTerms().isEmpty()) return Optional.empty();
        // Keep all budgets hard for color relaxation. Never relax an explicit must-have.
        if(f.color()!=null && !has(t,"bắt buộc|nhất định|phải|tuyệt đối|không đổi màu")) {
            var relaxed=new FashionCriteria(true,f.category(),null,f.size(),null,null,f.categoryGroup(),f.gender());
            var lookup=products.lookup(Intent.PRODUCT_RECOMMENDATION,with(slots,relaxed,slots.prices()));
            if(lookup.outcome()==ProductLookupResult.Outcome.DATABASE_FAILURE) return Optional.of(failure(raw));
            var candidates=lookup.products().stream().filter(p->available(p,null,f.size())).sorted(Comparator.comparing(ProductFacts::sku)).limit(3).toList();
            if(!candidates.isEmpty()) return Optional.of(reply(raw,false,
                "Không có kết quả đáp ứng toàn bộ điều kiện. Sản phẩm thay thế để tham khảo (khác màu yêu cầu " + f.color() + "; giữ loại, giới tính, size và ngân sách):\n"
                + String.join("\n",candidates.stream().map(p->p.sku()+": màu thay thế "+String.join(", ",availableColors(p,f.size()))+"; còn hàng đúng size; giá "+money(p.price())).toList()),candidates));
        }
        if(has(t,"tuyệt đối|tối đa|không được vượt|không vượt|không quá|bắt buộc|nhất định") || slots.prices().size()!=1) return Optional.empty();
        var price=slots.prices().getFirst();
        if(!Set.of(SlotExtractionResult.Comparison.LT,SlotExtractionResult.Comparison.LTE).contains(price.comparison()) || price.vnd().signum()<=0) return Optional.empty();
        var lookup=products.lookup(Intent.PRODUCT_RECOMMENDATION,with(slots,f,List.of()));
        if(lookup.outcome()==ProductLookupResult.Outcome.DATABASE_FAILURE) return Optional.of(failure(raw));
        var maxGap=price.vnd().multiply(NEAR_BUDGET_RATIO).min(NEAR_BUDGET_VND);
        var candidates=lookup.products().stream().filter(p->available(p,f.color(),f.size()) && p.price()!=null)
            .filter(p->p.price().compareTo(price.vnd())>=0 && p.price().subtract(price.vnd()).compareTo(maxGap)<=0)
            .sorted(Comparator.comparing(ProductFacts::price).thenComparing(ProductFacts::sku)).limit(3).toList();
        if(candidates.isEmpty()) return Optional.empty();
        return Optional.of(reply(raw,false,"Không có kết quả đáp ứng ngân sách ban đầu. Sản phẩm thay thế để tham khảo (chỉ nới ngân sách; giữ các điều kiện khác):\n"
            + String.join("\n",candidates.stream().map(p->p.sku()+": "+money(p.price())+"; vượt ngưỡng ngân sách "+money(p.price().subtract(price.vnd()))+"; còn hàng theo lựa chọn.").toList()),candidates));
    }
    private static boolean available(ProductFacts p,String color,String size) {
        var q=p.inventory().stock(color,size).quantity();return p.price()!=null&&p.price().signum()>=0&&q!=null&&q>0;
    }
    private static List<String> availableColors(ProductFacts p,String size) {
        return p.inventory().facts().colors().stream().sorted().filter(c->available(p,c,size)).toList();
    }
    private static SlotExtractionResult with(SlotExtractionResult s,FashionCriteria f,List<SlotExtractionResult.Price> prices) {
        return new SlotExtractionResult(s.customerText(),s.mentions(),s.productTerms(),s.skus(),s.categories(),s.attributes(),prices,s.unresolved(),s.issues(),f);
    }
    private FashionSemanticResolver.Resolution resolve(String t,MlAnalysis raw,Intent intent) {
        return new FashionSemanticResolver().resolve(t,new MlAnalysis(intent,raw.confidence(),raw.modelVersion(),List.of()),products.fashionReferences());
    }
    static DecisionResult reply(MlAnalysis raw,boolean clarify,String content,List<ProductFacts> ps) { return reply(raw.intent(),clarify,content,ps); }
    static DecisionResult reply(Intent raw,boolean clarify,String content,List<ProductFacts> ps) {
        var actions=ps.stream().limit(3).map(p->new QuickReply("Xem "+p.sku(),"Xem chi tiết "+p.sku())).toList();
        return new DecisionResult(clarify?CLARIFY:AUTO_REPLY,DecisionResult.ReasonCode.VERIFIED_ADVISORY,raw,
                new DecisionResult.AdvisoryEvidence(content,ps,actions),Intent.PRODUCT_INFO);
    }
    private static DecisionResult failure(MlAnalysis raw) { return failure(raw.intent()); }
    private static DecisionResult failure(Intent raw) { return new DecisionResult(HANDOFF,DecisionResult.ReasonCode.DATABASE_FAILURE,raw,null); }
    static boolean has(String text,String rule) { return Pattern.compile(CustomerText.bounded(rule)).matcher(text).find(); }
    static String money(BigDecimal price) { return price.stripTrailingZeros().toPlainString()+" VND"; }
    private static String detail(ProductFacts p,String key) {
        String d=p.detail(key);return d==null?"chưa xác minh":d;
    }
}
