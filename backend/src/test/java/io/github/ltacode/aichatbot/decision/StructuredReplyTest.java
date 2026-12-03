package io.github.ltacode.aichatbot.decision;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.message.BotResponseMetadata;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;
import static org.assertj.core.api.Assertions.*;

class StructuredReplyTest {
    final ObjectMapper json = new ObjectMapper();
    final BotReplyRenderer renderer = new BotReplyRenderer();
    ProductFacts product(int index, String color, String size, boolean unknown) throws Exception {
        var r=json.readTree(getClass().getResourceAsStream("/fp12-oracle.json")).get(index);
        var data=json.createObjectNode();data.set("fashion",r.get("fashion").deepCopy());
        if (unknown) for (var v:data.path("fashion").path("variants")) ((com.fasterxml.jackson.databind.node.ObjectNode)v).putNull("stock_qty");
        var facts=FashionProductFacts.read(data.get("fashion"));
        return new ProductFacts(UUID.randomUUID(),r.path("sku").asText(),r.path("name").asText(),r.path("category").asText(),
                r.path("price").decimalValue(),null,new ProductFacts.Attributes(null,null,null,null),
                new FashionProductFacts.Match(facts,color,size,false),data);
    }
    DecisionResult decision(List<ProductFacts> products, boolean truncated) {
        var lookup=new ProductLookupResult(ProductLookupResult.Outcome.RECOMMENDATION_RESULTS,products,truncated,List.of(),List.of(),List.of());
        return new DecisionResult(AUTO_REPLY,DecisionResult.ReasonCode.VERIFIED_PRODUCT_FACTS,Intent.PRODUCT_RECOMMENDATION,
                new DecisionResult.ProductEvidence(lookup,List.of(DecisionResult.ProductFact.PRICE),List.of()));
    }
    @ParameterizedTest @ValueSource(ints={1,3,4})
    void preservesTextEvidenceOrderAndDisclosesCardLimit(int count) throws Exception {
        var products=new java.util.ArrayList<ProductFacts>();for(int i=0;i<count;i++) products.add(product(i,null,null,false));
        var result=renderer.render(decision(products,false));
        assertThat(result.content()).contains("FP-001","249000 VND");
        var m=result.metadata();assertThat(m.suggestedProducts()).hasSize(Math.min(3,count));
        assertThat(m.suggestedProducts().stream().map(BotResponseMetadata.ProductSnapshot::sku)).containsExactlyElementsOf(products.stream().limit(3).map(ProductFacts::sku).toList());
        assertThat(m.resultInfo().matchedCount()).isEqualTo(count);assertThat(m.resultInfo().hasMore()).isEqualTo(count>3);
    }
    @Test void exactPairIsNotTotalAndActionsAreCanonical() throws Exception {
        var result=renderer.render(decision(List.of(product(0,"đen","L",false)),false));
        var card=result.metadata().suggestedProducts().getFirst();
        assertThat(card.stockQty()).isEqualTo(80);assertThat(card.matchedVariant().stockQty()).isEqualTo(17);
        assertThat(result.metadata().quickReplies()).hasSize(3).allSatisfy(q->assertThat(q.message()).contains("FP-001"));
    }
    @ParameterizedTest @ValueSource(strings={"color","size"})
    void subtotalsDoNotInventAnExactPair(String selection) throws Exception {
        var card=renderer.render(decision(List.of(product(0,selection.equals("color")?"đen":null,selection.equals("size")?"L":null,false)),false)).metadata().suggestedProducts().getFirst();
        assertThat(card.matchedVariant()).isNull();assertThat(card.stockQty()).isEqualTo(80);
    }
    @Test void zeroAndUnknownStayDistinct() throws Exception {
        assertThat(renderer.render(decision(List.of(product(29,null,null,false)),false)).metadata().suggestedProducts().getFirst().stockQty()).isZero();
        assertThat(renderer.render(decision(List.of(product(0,null,null,true)),false)).metadata().suggestedProducts().getFirst().stockQty()).isNull();
    }
    @Test void truncatedLookupNeverClaimsAnExactTotal() throws Exception {
        var m=renderer.render(decision(List.of(product(0,null,null,false)),true)).metadata();
        assertThat(m.resultInfo().matchedCount()).isNull();assertThat(m.resultInfo().hasMore()).isTrue();
    }
    @ParameterizedTest @ValueSource(strings={"NO_MATCHING_PRODUCTS","OUTSIDE_DEMO_CATALOG","AMBIGUOUS_PRODUCT"})
    void clarificationNeverCreatesFakeCardsOrRelaxesCriteria(String reason) {
        var d=new DecisionResult(CLARIFY,DecisionResult.ReasonCode.valueOf(reason),Intent.PRODUCT_INFO,
                new DecisionResult.ProductEvidence(new ProductLookupResult(ProductLookupResult.Outcome.NOT_FOUND,List.of(),false,List.of(),List.of(),List.of()),List.of(),List.of()));
        var r=renderer.render(d);assertThat(r.content()).isNotBlank();assertThat(r.metadata().suggestedProducts()).isEmpty();
        assertThat(r.metadata().quickReplies()).isEmpty();
    }
    @Test void humanHandoffHasNoBotMetadata() {
        assertThat(renderer.render(new DecisionResult(HANDOFF,DecisionResult.ReasonCode.HUMAN_SUPPORT_REQUESTED,Intent.COMPLAINT,null)).metadata()).isNull();
    }
    @Test void greetingAddsSupportedActionsWithoutChangingApprovedText() {
        var r=renderer.render(new DecisionResult(AUTO_REPLY,DecisionResult.ReasonCode.APPROVED_GREETING,Intent.GREETING,new DecisionResult.GreetingEvidence(DecisionEngine.GREETING)));
        assertThat(r.content()).isEqualTo(DecisionEngine.GREETING);assertThat(r.metadata().replyKind()).isEqualTo("GENERAL");
        assertThat(r.metadata().quickReplies()).extracting(BotResponseMetadata.QuickReply::message).containsExactly("Tìm áo thun","Tìm quần jeans nam","Tìm áo khoác dưới 500k");
    }
    @Test void jsonRoundTripIsASnapshotNotALiveProductReference() throws Exception {
        var p=product(0,null,null,false);var m=renderer.render(decision(List.of(p),false)).metadata();var saved=m.toJson();
        ((com.fasterxml.jackson.databind.node.ObjectNode)p.catalogSource().path("fashion").path("variants").get(0)).put("stock_qty",999);
        assertThat(BotResponseMetadata.read(saved)).isEqualTo(m);assertThat(m.suggestedProducts().getFirst().stockQty()).isEqualTo(80);
        assertThat(saved.toString()).doesNotContain("confidence","catalogSource","token","evidence");
    }
    @Test void duplicateOrInvalidEvidenceDoesNotProduceMetadata() throws Exception {
        var p=product(0,null,null,false);var r=renderer.render(decision(List.of(p,p),false));
        assertThat(r.status()).isEqualTo(BotReplyRenderer.Status.INVALID_EVIDENCE);assertThat(r.metadata()).isNull();
    }
}
