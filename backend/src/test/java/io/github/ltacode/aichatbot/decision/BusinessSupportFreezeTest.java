package io.github.ltacode.aichatbot.decision;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.faq.FaqMatchingService;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.product.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Twelve bounded business scenarios for the final micro hotfix. */
class BusinessSupportFreezeTest {
    final ProductLookupService products=mock(ProductLookupService.class);
    final FaqMatchingService faqs=mock(FaqMatchingService.class);
    final BusinessAiDecisionProvider provider=new BusinessAiDecisionProvider(
            new DecisionEngine(new DecisionThreshold(new BigDecimal("0.8"))),products,faqs,true);
    final BotReplyRenderer renderer=new BotReplyRenderer();
    MlAnalysis analysis(MlAnalysis.Intent intent) {return new MlAnalysis(intent,new BigDecimal("0.99"),"freeze-fixture",List.of());}

    static Stream<Arguments> categories() {
        var shirts=List.of("áo thun","áo sơ mi","hoodie","ao_len");
        var pants=List.of("quần jeans","quần kaki");
        var union=new ArrayList<>(shirts);union.addAll(pants);
        var all=new ArrayList<>(union);all.addAll(List.of("váy","đồ thể thao","phu_kien"));
        return Stream.of(
            Arguments.of("CATEGORY-01",List.of("Shop bán những loại quần nào?"),pants),
            Arguments.of("CATEGORY-02",List.of("Shop bán những loại áo nào?"),shirts),
            Arguments.of("CATEGORY-03",List.of("Shop bán những loại quần áo nào?","Shop bán những loại áo quần nào?","Shop bán những loại quần và áo nào?"),union),
            Arguments.of("CATEGORY-04",List.of("Shop bán những loại áo và quần nào?"),union),
            Arguments.of("CATEGORY-05",List.of("Shop bán gì?"),all));
    }
    @ParameterizedTest(name="{0}") @MethodSource("categories")
    void categoryScopeComesOnlyFromCatalog(String id,List<String> inputs,List<String> expected) {
        // Active query fixture includes future categories and a duplicate, but no inactive ao_khoac.
        when(products.fashionCategories()).thenReturn(List.of("ao_thun","ao_so_mi","hoodie","ao_len",
                "quan_jeans","quan_kaki","vay","do_the_thao","phu_kien","quan_jeans"));
        for(String input:inputs) {
            var decision=provider.decide(input,analysis(GREETING));
            assertThat(decision.reasonCode()).isEqualTo(DecisionResult.ReasonCode.VERIFIED_ADVISORY);
            assertThat(decision.decision()).isEqualTo(AUTO_REPLY);
            var reply=renderer.render(decision);
            assertThat(reply.status()).isEqualTo(BotReplyRenderer.Status.RENDERED);
            String prefix="Các danh mục đang có trong catalog: ";
            assertThat(reply.content()).startsWith(prefix).endsWith(".");
            var actual=Arrays.asList(reply.content().substring(prefix.length(),reply.content().length()-1).split(", "));
            assertThat(actual).containsExactlyInAnyOrderElementsOf(expected).doesNotHaveDuplicates().doesNotContain("áo khoác");
            assertThat(reply.metadata().suggestedProducts()).isEmpty();
        }
        verify(products,never()).lookup(any(),any());
        verifyNoInteractions(faqs);
    }
    @Test void category06SearchKeepsStrictBudgetAndProductEvidence() throws Exception {
        var row=new ObjectMapper().readTree(getClass().getResourceAsStream("/fp12-oracle.json")).get(0);
        var source=new ObjectMapper().createObjectNode();source.set("fashion",row.get("fashion"));
        var facts=FashionProductFacts.read(source.get("fashion"));
        var p=new ProductFacts(new UUID(0,1),"FP-001",row.path("name").asText(),"ao_thun",new BigDecimal("249000"),null,
                new ProductFacts.Attributes(null,null,null,null),new FashionProductFacts.Match(facts,null,null,false),source);
        when(products.fashionReferences()).thenReturn(List.of(p.name()));
        when(products.lookup(any(),any())).thenReturn(new ProductLookupResult(ProductLookupResult.Outcome.RECOMMENDATION_RESULTS,
                List.of(p),false,List.of(),List.of(),List.of()));
        var decision=provider.decide("Tìm áo thun dưới 300k.",analysis(PRODUCT_RECOMMENDATION));
        assertThat(decision.reasonCode()).isEqualTo(DecisionResult.ReasonCode.VERIFIED_PRODUCT_FACTS);
        assertThat(decision.evidence()).isInstanceOf(DecisionResult.ProductEvidence.class);
        var slots=((DecisionResult.ProductEvidence)decision.evidence()).slots();
        assertThat(slots.fashion().category()).isEqualTo("ao_thun");
        assertThat(slots.prices()).singleElement().satisfies(price->{
            assertThat(price.comparison()).isEqualTo(io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LT);
            assertThat(price.vnd()).isEqualByComparingTo("300000");
        });
        assertThat(renderer.render(decision).metadata().suggestedProducts()).singleElement().satisfies(card->assertThat(card.sku()).isEqualTo("FP-001"));
        verify(products,never()).fashionCategories();
    }
    static Stream<Arguments> talk() {
        return Stream.of(
            Arguments.of("TALK-01","Tạm biệt và hẹn gặp lại.","hẹn gặp lại"),
            Arguments.of("TALK-02","Tạm biệt.","hẹn gặp lại"),
            Arguments.of("TALK-03","Bye.","hẹn gặp lại"),
            Arguments.of("TALK-04","Xin chào.","Xin chào"),
            Arguments.of("TALK-05","Cảm ơn bạn nhé.","rất vui"));
    }
    @ParameterizedTest(name="{0}") @MethodSource("talk")
    void smallTalkHasNoLifecycleOrCatalogSideEffects(String id,String input,String expected) {
        var decision=provider.decide(input,analysis(GREETING));
        var reply=renderer.render(decision);
        assertThat(decision.decision()).isEqualTo(AUTO_REPLY);
        assertThat(reply.content()).contains(expected);
        assertThat(reply.metadata().suggestedProducts()).isEmpty();
        if(!id.equals("TALK-04")) {
            assertThat(decision.reasonCode()).isEqualTo(DecisionResult.ReasonCode.VERIFIED_ADVISORY);
            assertThat(reply.content()).doesNotContain("Xin chào");
        }
        // This routing layer has only read dependencies; neither may be invoked by small talk.
        verifyNoInteractions(products,faqs);
    }
    @Test void safety01HumanWinsAndFarewellDoesNotConsumeBusinessRequests() {
        for(String text:List.of("Tôi muốn gặp nhân viên.","Tạm biệt và hẹn gặp lại, tôi muốn gặp nhân viên.")) {
            var decision=provider.decide(text,analysis(GREETING));
            assertThat(decision.decision()).isEqualTo(HANDOFF);
            assertThat(decision.reasonCode()).isEqualTo(DecisionResult.ReasonCode.HUMAN_SUPPORT_REQUESTED);
            assertThat(renderer.render(decision).metadata()).isNull();
        }
        assertThat(new BusinessSupport(products,faqs).decide("Tạm biệt và hẹn gặp lại, tìm áo thun dưới 300k.",analysis(PRODUCT_RECOMMENDATION))).isEmpty();
        verifyNoInteractions(products,faqs);
    }
}
