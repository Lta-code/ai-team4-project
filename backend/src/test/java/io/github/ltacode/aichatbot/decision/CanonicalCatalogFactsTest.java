package io.github.ltacode.aichatbot.decision;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.faq.FaqMatchingService;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.product.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;

class CanonicalCatalogFactsTest {
    final ProductLookupService products=mock(ProductLookupService.class);
    final FaqMatchingService faqs=mock(FaqMatchingService.class);
    final BusinessAiDecisionProvider provider=new BusinessAiDecisionProvider(
            new DecisionEngine(new DecisionThreshold(new BigDecimal("0.80"))),products,faqs,true);
    MlAnalysis low() { return new MlAnalysis(MlAnalysis.Intent.PRODUCT_INFO,new BigDecimal("0.49"),"phobert-joint-v1",List.of()); }
    @ParameterizedTest @org.junit.jupiter.params.provider.EnumSource(value=MlAnalysis.Intent.class,names={"PRODUCT_INFO","ORDER_STATUS"})
    void canonicalLiteralFactsUseVerifiedCatalogWithoutInventingModelConfidence(MlAnalysis.Intent intent) throws Exception {
        var row=new ObjectMapper().readTree(getClass().getResourceAsStream("/fp12-oracle.json")).get(4);
        var attrs=new ObjectMapper().createObjectNode();attrs.set("fashion",row.get("fashion"));
        var p=new ProductFacts(UUID.randomUUID(),row.path("sku").asText(),row.path("name").asText(),row.path("category").asText(),
                row.path("price").decimalValue(),null,new ProductFacts.Attributes(null,null,null,null),
                new FashionProductFacts.Match(FashionProductFacts.read(row.get("fashion")),null,null,false),attrs);
        when(products.fashionReferences()).thenReturn(List.of(p.name()));
        when(products.lookup(eq(MlAnalysis.Intent.PRODUCT_INFO),any())).thenReturn(new ProductLookupResult(
                ProductLookupResult.Outcome.RESOLVED,List.of(p),false,List.of(new ProductLookupResult.ReferenceResult(
                new ProductLookupResult.Reference(ProductLookupResult.ReferenceKind.SKU,p.sku()),ProductLookupResult.Match.EXACT_MATCH,List.of(p),false)),List.of(),List.of()));
        var raw=new MlAnalysis(intent,low().confidence(),low().modelVersion(),List.of());
        var result=provider.decide("Thông tin sản phẩm FP-005",raw);
        assertEquals(AUTO_REPLY,result.decision());
        assertEquals(new BigDecimal("0.49"),raw.confidence());
        assertEquals(intent,result.originalIntent());
        assertTrue(new BotReplyRenderer().render(result).content().contains("FP-005"));
        assertTrue(new BotReplyRenderer().render(result).content().contains("Số lượng tồn ghi nhận: "+p.stockQty()));
    }
    @ParameterizedTest @ValueSource(strings={"Thông tin sản phẩm", "Tìm áo thun dưới 300k", "FP-005 và FP-006 giá bao nhiêu?",
            "FP-005 bảo hành thế nào?", "FP-005 rẻ nhất", "Tôi không muốn hỏi giá FP-005"})
    void ambiguousUnsupportedOrOpenEndedRequestsKeepConfidencePolicy(String text) {
        when(products.fashionReferences()).thenReturn(List.of());
        assertEquals(CLARIFY,provider.decide(text,low()).decision());
        verify(products,never()).lookup(any(),any());
    }
    @ParameterizedTest @ValueSource(strings={"FP-005 tôi muốn gặp nhân viên", "Đơn của tôi mua FP-005 bị giao sai, tôi khiếu nại",
            "Đơn của tôi mua FP-005 đang ở đâu?"})
    void humanComplaintAndPersonalCaseStillWinBeforeCatalog(String text) {
        assertEquals(HANDOFF,provider.decide(text,low()).decision());verifyNoInteractions(products);
    }
    @Test void mlFailureAndInvalidModelStillFailClosedEvenWithCanonicalSku() {
        assertEquals(HANDOFF,provider.decide("Giá FP-005",null).decision());
        var invalid=new MlAnalysis(MlAnalysis.Intent.PRODUCT_INFO,new BigDecimal("1.01"),"phobert-joint-v1",List.of());
        assertEquals(HANDOFF,provider.decide("Giá FP-005",invalid).decision());verifyNoInteractions(products);
    }
    @Test void fallbackLabelDoesNotBecomeAProductFactRequest() {
        var raw=new MlAnalysis(MlAnalysis.Intent.FALLBACK,new BigDecimal("0.49"),"phobert-joint-v1",List.of());
        assertEquals(CLARIFY,provider.decide("Giá FP-005",raw).decision());verifyNoInteractions(products);
    }
    @Test void databaseFailureStillHandsOffOnTheLiteralCatalogPath() {
        when(products.fashionReferences()).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic dependency failure"));
        var result=provider.decide("Thông tin sản phẩm FP-005",low());
        assertEquals(HANDOFF,result.decision());assertEquals(DecisionResult.ReasonCode.DATABASE_FAILURE,result.reasonCode());
    }
}
