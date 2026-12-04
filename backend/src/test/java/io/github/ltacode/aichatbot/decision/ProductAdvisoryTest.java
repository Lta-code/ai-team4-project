package io.github.ltacode.aichatbot.decision;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.product.*;
import io.github.ltacode.aichatbot.slot.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductAdvisoryTest {
    final ProductLookupService catalog=mock(ProductLookupService.class);
    final List<ProductFacts> data=new ArrayList<>();
    final MlAnalysis raw=new MlAnalysis(PRODUCT_INFO,new BigDecimal("0.97"),"phobert-test",List.of());
    ProductAdvisory advice=new ProductAdvisory(catalog);
    @BeforeEach void setup() throws Exception {
        var json=new ObjectMapper();int i=0;
        for(var row:json.readTree(getClass().getResourceAsStream("/fp12-oracle.json"))) {
            var source=json.createObjectNode();source.set("fashion",row.get("fashion"));source.put("material","Cotton fixture");source.put("gender_target","nam");
            var facts=FashionProductFacts.read(source.get("fashion"));
            data.add(new ProductFacts(new UUID(0,++i),row.path("sku").asText(),row.path("name").asText(),row.path("category").asText(),row.path("price").decimalValue(),null,
                new ProductFacts.Attributes(null,null,null,null),new FashionProductFacts.Match(facts,null,null,false),source));
        }
        when(catalog.fashionReferences()).thenAnswer(a->data.stream().map(ProductFacts::name).toList());
        when(catalog.lookup(any(),any())).thenAnswer(a->lookup(a.getArgument(0),a.getArgument(1)));
    }
    // Fixture query, independent of ranking/renderer. Query constraints are also asserted explicitly below.
    ProductLookupResult lookup(MlAnalysis.Intent intent,SlotExtractionResult slots) {
        var f=slots.fashion();
        var rows=data.stream().filter(p->slots.skus().isEmpty() || slots.skus().contains(p.sku()))
            .filter(p->f.category()==null || f.category().equals(p.category()))
            .filter(p->f.color()==null || p.inventory().facts().colors().contains(f.color()))
            .filter(p->f.size()==null || p.inventory().facts().sizes().containsKey(f.size()))
            .filter(p->slots.prices().stream().allMatch(price->switch(price.comparison()) {
                case LT -> p.price().compareTo(price.vnd())<0;case LTE -> p.price().compareTo(price.vnd())<=0;
                case GT -> p.price().compareTo(price.vnd())>0;case GTE -> p.price().compareTo(price.vnd())>=0;default->false;
            })).toList();
        var refs=slots.skus().stream().map(sku->{var match=rows.stream().filter(p->p.sku().equals(sku)).toList();
            return new ProductLookupResult.ReferenceResult(new ProductLookupResult.Reference(ProductLookupResult.ReferenceKind.SKU,sku),match.size()==1?ProductLookupResult.Match.EXACT_MATCH:ProductLookupResult.Match.NOT_FOUND,match,false);}).toList();
        var outcome=intent==PRODUCT_COMPARISON?(slots.skus().size()==2&&rows.size()==2?ProductLookupResult.Outcome.RESOLVED:ProductLookupResult.Outcome.PARTIAL_COMPARISON)
            :rows.isEmpty()?ProductLookupResult.Outcome.NOT_FOUND:slots.skus().isEmpty()?ProductLookupResult.Outcome.RECOMMENDATION_RESULTS:ProductLookupResult.Outcome.RESOLVED;
        return new ProductLookupResult(outcome,rows,false,refs,List.of(),List.of());
    }
    BotReplyRenderer.Result run(String s) {return new BotReplyRenderer().render(advice.explicit(s,raw).orElseThrow());}
    @ParameterizedTest @ValueSource(strings={"175cm","175 cm","1m75","1m 75","1.75m","1,75m","cao 175"})
    void heightForms(String h) {var b=BodyMeasurements.read(h+", nặng 70kg");assertThat(b.heightCm()).isEqualByComparingTo("175");assertThat(b.weightKg()).isEqualByComparingTo("70");assertThat(b.invalid()).isFalse();}
    @Test void decimalWeightAndUnits() {for(String w:List.of("70.5kg","70,5 kg","70 cân","nặng 70")) {var b=BodyMeasurements.read("1m75 "+w);assertThat(b.weightKg()).isEqualByComparingTo(w.contains("5")?"70.5":"70");}}
    @Test void completeAdviceUsesExistingPerProductChart() {var r=run("Tôi cao 1m75 nặng 70kg mặc áo thun size gì?");assertThat(r.content()).contains("175 cm","70 kg","XL","SYNTHETIC_DEMO_GUIDELINE","không đảm bảo");assertThat(r.metadata().suggestedProducts()).extracting(p->p.sku()).containsExactly("FP-001","FP-003");}
    @ParameterizedTest @ValueSource(strings={"Tôi cao 1m75","Tôi nặng 70kg","Tôi cao 1m75 nặng 70kg"})
    void missingInputAsksWithoutAssumingCategory(String t) {var r=run(t);assertThat(r.content()).containsAnyOf("cho shop biết thêm","loại trang phục");assertThat(r.metadata().suggestedProducts()).isEmpty();}
    @ParameterizedTest @ValueSource(strings={"cao 5m nặng 70kg áo thun","cao 1m75 nặng -10kg áo thun","cao 175cm nặng 700kg áo thun"})
    void invalidNumbersNeverRecommend(String t) {assertThat(run(t).content()).contains("kiểm tra lại");assertThat(run(t).metadata().suggestedProducts()).isEmpty();}
    @Test void chartBoundaryAndOutsideRange() {
        assertThat(run("cao 171cm nặng 66kg FP-001 size gì").content()).contains("L hoặc XL","ranh giới");
        assertThat(run("cao 171.01cm nặng 66.01kg FP-001 size gì").content()).contains("size tham khảo XL").doesNotContain("L hoặc XL");
        assertThat(run("cao 190cm nặng 90kg FP-001 size gì").content()).contains("chưa khớp");
        assertThat(run("cao 175cm nặng 70kg quần jeans size gì").content()).contains("chưa hỗ trợ chart");
    }
    @Test void zeroExactPairDoesNotBecomeAvailable() {
        var p=data.getFirst(); var source=p.catalogSource().deepCopy();
        for(var v:source.path("fashion").path("variants")) if(v.path("color").asText().equals("đen")&&v.path("size").asText().equals("XL")) ((com.fasterxml.jackson.databind.node.ObjectNode)v).put("stock_qty",0);
        var f=FashionProductFacts.read(source.get("fashion"));
        data.set(0,new ProductFacts(p.id(),p.sku(),p.name(),p.category(),p.price(),null,p.attributes(),new FashionProductFacts.Match(f,null,null,false),source));
        assertThat(run("cao 175cm nặng 70kg FP-001 màu đen size gì").content()).contains("đen / XL: hết hàng (0)");
    }
    @Test void compareTwoAndPriceDifference() {var r=run("So sánh FP-001 và FP-002");assertThat(r.content()).contains("FP-002 rẻ hơn FP-001 80000 VND","Cotton fixture","Giới tính: nam");assertThat(r.metadata().suggestedProducts()).hasSize(2);}
    @ParameterizedTest @ValueSource(strings={"So sánh FP-001","So sánh FP-001 và FP-999","So sánh FP-001 với áo sơ mi"})
    void comparisonMissingUnknownOrAmbiguous(String t) {assertThat(run(t).content()).contains("hai");assertThat(run(t).metadata().suggestedProducts()).isEmpty();}
    @Test void duplicateAndThreeProductsAreNotSilentlyDropped() {assertThat(run("So sánh FP-001 FP-001").content()).contains("cùng một");assertThat(run("So sánh FP-001 FP-002 FP-003").content()).contains("chọn đúng hai");}
    @Test void samePriceColorSizeAndSubjectiveNoWinner() {
        var p=data.get(1);data.set(1,new ProductFacts(p.id(),p.sku(),p.name(),p.category(),data.getFirst().price(),null,p.attributes(),p.fashion(),p.catalogSource()));
        assertThat(run("FP-001 và FP-002 cái nào tốt hơn?").content()).contains("bằng giá","Màu chung","chỉ FP-001","Số size hỗ trợ","chưa có dữ liệu để kết luận");
    }
    SlotExtractionResult slots(String t) {return new FashionSemanticResolver().resolve(t,new MlAnalysis(PRODUCT_RECOMMENDATION,raw.confidence(),raw.modelVersion(),List.of()),data.stream().map(ProductFacts::name).toList()).slots();}
    Optional<DecisionResult> alt(String t) {var s=slots(t);return advice.alternative(t,PRODUCT_RECOMMENDATION,s,new ProductLookupResult(ProductLookupResult.Outcome.NOT_FOUND,List.of(),false,List.of(),List.of(),List.of()));}
    @Test void colorAlternativeKeepsSizeCategoryGenderAndBudget() {
        String t="Tìm áo thun nam màu hồng size L dưới 300k";var s=slots(t);
        var d=alt(t).orElseThrow();assertThat(new BotReplyRenderer().render(d).content()).contains("thay thế","khác màu","giữ loại");
        verify(catalog).lookup(eq(PRODUCT_RECOMMENDATION),argThat(x->x.fashion().color()==null&&"L".equals(x.fashion().size())&&"nam".equals(x.fashion().gender())&&x.prices().equals(s.prices())));
    }
    @Test void nearBudgetLabelAndStableRanking() {var r=new BotReplyRenderer().render(alt("Tìm áo thun dưới 150k").orElseThrow());assertThat(r.content()).contains("thay thế","169000 VND","19000 VND");assertThat(r.metadata().suggestedProducts()).extracting(p->p.sku()).containsExactly("FP-002");}
    @ParameterizedTest @ValueSource(strings={"Tìm áo thun tuyệt đối không quá 150k","Tìm áo thun dưới 1k"})
    void hardOrFarBudgetNeverRelaxed(String t) {assertThat(alt(t)).isEmpty();}
    @Test void unknownAndZeroInventoryRejectedAndLimitStable() {
        var s=slots("Tìm áo thun dưới 150k");
        doReturn(new ProductLookupResult(ProductLookupResult.Outcome.RECOMMENDATION_RESULTS,List.of(data.get(29)),false,List.of(),List.of(),List.of())).when(catalog).lookup(any(),any());
        assertThat(advice.alternative(s.customerText(),PRODUCT_RECOMMENDATION,s,new ProductLookupResult(ProductLookupResult.Outcome.NOT_FOUND,List.of(),false,List.of(),List.of(),List.of()))).isEmpty();
        assertThat(alt("Tìm áo thun size XXL dưới 300k")).isEmpty();
    }
    @Test void exactUnknownSkuAndOutOfDomainDoNotTriggerAlternatives() {
        assertThat(advice.explicit("Tai nghe cao 175cm",raw)).isEmpty();
        var s=slots("FP-999 giá bao nhiêu");assertThat(advice.alternative(s.customerText(),PRODUCT_INFO,s,lookup(PRODUCT_INFO,s))).isEmpty();
        var exact=lookup(PRODUCT_RECOMMENDATION,slots("Tìm áo thun dưới 300k"));
        assertThat(advice.alternative("Tìm áo thun dưới 300k",PRODUCT_RECOMMENDATION,slots("Tìm áo thun dưới 300k"),exact)).isEmpty();
    }
    @Test void comparisonSizeCountQuestionIsNotASizeFilter() {
        assertThat(run("FP-001 và FP-002 cái nào nhiều size hơn?").content()).contains("Số size hỗ trợ: FP-001 = 3, FP-002 = 3");
    }
    @Test void unknownSizeInventoryIsNotInStock() {
        var p=data.getFirst();var source=p.catalogSource().deepCopy();
        for(var v:source.path("fashion").path("variants")) ((com.fasterxml.jackson.databind.node.ObjectNode)v).putNull("stock_qty");
        var f=FashionProductFacts.read(source.get("fashion"));
        data.set(0,new ProductFacts(p.id(),p.sku(),p.name(),p.category(),p.price(),null,p.attributes(),new FashionProductFacts.Match(f,null,null,false),source));
        assertThat(run("cao 175cm nặng 70kg FP-001 size gì").content()).contains("XL: chưa xác minh tồn kho");
    }
    @Test void bareNumbersDoNotBecomeBodyMeasurements() {
        assertThat(advice.explicit("FP-175 giá 70000đ còn 175 sản phẩm",raw)).isEmpty();
        assertThat(BodyMeasurements.read("cao 175 70kg hoặc 80kg").invalid()).isTrue();
    }
    @Test void alternativeRankingCapsThreeAndIsStableUnderCandidateReordering() {
        var base=data.getFirst();var candidates=new ArrayList<ProductFacts>();
        for(int i=4;i>=1;i--) candidates.add(new ProductFacts(new UUID(1,i),"FP-10"+i,base.name(),base.category(),new BigDecimal("169000"),null,base.attributes(),base.fashion(),base.catalogSource()));
        doReturn(new ProductLookupResult(ProductLookupResult.Outcome.RECOMMENDATION_RESULTS,candidates,false,List.of(),List.of(),List.of())).when(catalog).lookup(any(),any());
        var one=new BotReplyRenderer().render(alt("Tìm áo thun dưới 150k").orElseThrow());
        assertThat(one.metadata().suggestedProducts()).extracting(p->p.sku()).containsExactly("FP-101","FP-102","FP-103");
        Collections.reverse(candidates);
        doReturn(new ProductLookupResult(ProductLookupResult.Outcome.RECOMMENDATION_RESULTS,candidates,false,List.of(),List.of(),List.of())).when(catalog).lookup(any(),any());
        assertThat(new BotReplyRenderer().render(alt("Tìm áo thun dưới 150k").orElseThrow()).metadata()).isEqualTo(one.metadata());
    }
    @Test void alternativeRejectsUnknownAndZeroRequestedSizeDespitePositiveTotal() {
        var p=data.getFirst();var candidates=new ArrayList<ProductFacts>();
        for(boolean unknown:List.of(false,true)) {
            var source=p.catalogSource().deepCopy();
            for(var v:source.path("fashion").path("variants")) {
                var node=(com.fasterxml.jackson.databind.node.ObjectNode)v;
                if(unknown) node.putNull("stock_qty");else if(node.path("size").asText().equals("L")) node.put("stock_qty",0);
            }
            var f=FashionProductFacts.read(source.get("fashion"));
            candidates.add(new ProductFacts(p.id(),p.sku(),p.name(),p.category(),new BigDecimal("169000"),null,p.attributes(),new FashionProductFacts.Match(f,null,"L",false),source));
        }
        assertThat(candidates.getFirst().stockQty()).isPositive();
        assertThat(candidates.getLast().stockQty()).isNull();
        doReturn(new ProductLookupResult(ProductLookupResult.Outcome.RECOMMENDATION_RESULTS,candidates,false,List.of(),List.of(),List.of())).when(catalog).lookup(any(),any());
        assertThat(alt("Tìm áo thun size L dưới 150k")).isEmpty();
    }
    @Test void safetyAndMlFailureRemainFirstAtProvider() {
        var p=new BusinessAiDecisionProvider(new DecisionEngine(new DecisionThreshold(new BigDecimal("0.8"))),catalog,mock(io.github.ltacode.aichatbot.faq.FaqMatchingService.class),true);
        assertThat(p.decide("Tôi muốn gặp nhân viên so sánh FP-001 FP-002",raw).decision()).isEqualTo(HANDOFF);
        assertThat(p.decide("So sánh FP-001 FP-002",null).reasonCode()).isEqualTo(DecisionResult.ReasonCode.ML_FAILURE);
        assertThat(p.decide("cao 1m75 nặng 70kg áo thun",new MlAnalysis(PRODUCT_INFO,new BigDecimal("0.1"),"real-test",List.of())).originalIntent()).isEqualTo(PRODUCT_INFO);
    }
}
