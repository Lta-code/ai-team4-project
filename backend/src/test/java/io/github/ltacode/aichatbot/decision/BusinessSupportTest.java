package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.faq.*;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.product.ProductLookupService;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;

class BusinessSupportTest {
    final ProductLookupService products=mock(ProductLookupService.class);
    final FaqMatchingService faqs=mock(FaqMatchingService.class);
    final MlAnalysis raw=new MlAnalysis(MlAnalysis.Intent.PRODUCT_INFO,new BigDecimal("0.95"),"model-test",List.of());
    final BusinessSupport support=new BusinessSupport(products,faqs);
    @BeforeEach void setup() {
        when(faqs.match(anyString(),any())).thenAnswer(a->new FaqMatchResult(a.getArgument(1),null,List.of(),FaqMatchResult.Outcome.FAQ_NOT_AVAILABLE,null));
        when(faqs.businessPolicy(any())).thenReturn(new FaqMatchingService.BusinessPolicy(FaqMatchResult.Outcome.FAQ_NOT_AVAILABLE,null));
    }
    String render(String t) {return new BotReplyRenderer().render(support.decide(t,raw).orElseThrow()).content();}
    void policy(FaqSubtopic topic,String answer) {
        var intent=topic.legacyIntent()==io.github.ltacode.aichatbot.intent.IntentCode.SHIPPING_POLICY?MlAnalysis.Intent.SHIPPING_INFO:MlAnalysis.Intent.RETURN_REFUND;
        var match=new FaqMatchResult(intent,topic.legacyIntent(),List.of(topic),FaqMatchResult.Outcome.MATCHED,new FaqMatchResult.Evidence(UUID.randomUUID(),topic.legacyIntent(),topic,answer));
        doReturn(match).when(faqs).match(anyString(),eq(intent));
    }
    @Test void shippingPhrasingsReturnExactActiveAnswer() {policy(FaqSubtopic.SHIPPING_TIME,"Thời gian demo 2–4 ngày, không cam kết.");for(String t:List.of("Shop giao hàng bao lâu?","Ship mất mấy ngày?","Bao giờ nhận được hàng?")) assertThat(render(t)).isEqualTo("Thời gian demo 2–4 ngày, không cam kết.");}
    @Test void missingShippingFeeDoesNotInvent() {assertThat(render("Phí ship bao nhiêu?")).contains("chưa có thông tin").doesNotContain("30000","miễn phí");}
    @Test void codVerifiedAndMissingStayDistinct() {
        assertThat(render("Có COD không?")).contains("chưa có thông tin");
        doReturn(new FaqMatchingService.BusinessPolicy(FaqMatchResult.Outcome.MATCHED,"COD chỉ áp dụng theo fixture đã duyệt.")).when(faqs).businessPolicy(FaqMatchingService.BusinessTopic.COD);
        assertThat(render("Nhận hàng rồi trả tiền được không?")).isEqualTo("COD chỉ áp dụng theo fixture đã duyệt.");
    }
    @Test void generalExchangeUsesApprovedPolicyWithoutOrderId() {policy(FaqSubtopic.RETURN_CONDITIONS,"Đổi 7 ngày, còn nhãn, chưa sử dụng.");for(String t:List.of("Có đổi size được không?","Mặc không vừa có đổi được không?","Shop cho đổi hàng không?")) assertThat(render(t)).isEqualTo("Đổi 7 ngày, còn nhãn, chưa sử dụng.");}
    @Test void inspectionPermissionIsNotElectronicsInspectionChecklist() {for(String t:List.of("Có được kiểm hàng không?","Có được xem hàng trước khi nhận không?")) assertThat(render(t)).contains("chưa có thông tin");verify(faqs,times(2)).businessPolicy(FaqMatchingService.BusinessTopic.INSPECTION_PERMISSION);verify(faqs,never()).match(anyString(),any());}
    BusinessAiDecisionProvider provider() {return new BusinessAiDecisionProvider(new DecisionEngine(new DecisionThreshold(new BigDecimal("0.8"))),products,faqs,true);}
    @Test void personalExchangeRemainsHandoff() {assertThat(provider().decide("Tôi muốn đổi áo trong đơn hàng của tôi",raw).reasonCode()).isEqualTo(DecisionResult.ReasonCode.PERSONAL_CASE);verify(faqs,never()).match(anyString(),any());}
    @Test void explicitHumanWinsOverFaq() {assertThat(provider().decide("Tôi muốn gặp nhân viên để đổi hàng",raw).decision()).isEqualTo(HANDOFF);verify(faqs,never()).match(anyString(),any());}
    @Test void negatedHumanDoesNotBlockGeneralPolicy() {policy(FaqSubtopic.RETURN_CONDITIONS,"Policy đổi đã duyệt");assertThat(provider().decide("Tôi không muốn gặp nhân viên, chỉ muốn biết chính sách đổi size",raw).decision()).isEqualTo(AUTO_REPLY);}
    @Test void personalOrderDoesNotLeakOrLookUpData() {assertThat(provider().decide("Đơn hàng của tôi chưa đến",raw).decision()).isEqualTo(HANDOFF);verifyNoInteractions(products);}
    @Test void capabilitiesOnlyAdvertiseImplementedScope() {var r=new BotReplyRenderer().render(support.decide("Bạn làm được gì?",raw).orElseThrow());assertThat(r.content()).contains("tham khảo","so sánh","chưa tự xử lý");assertThat(r.metadata().quickReplies()).hasSize(3);assertThat(r.metadata().suggestedProducts()).isEmpty();}
    @Test void categoriesComeFromActiveCatalog() {when(products.fashionCategories()).thenReturn(List.of("ao_thun","quan_jeans","quan_kaki"));assertThat(render("Shop bán những loại quần nào?")).contains("quần jeans","quần kaki").doesNotContain("áo thun","quần short");}
    @Test void categoryListDoesNotInventEmptyCatalog() {when(products.fashionCategories()).thenReturn(List.of());assertThat(render("Shop bán gì?")).contains("chưa xác minh");}
    @Test void thanksIsNotGreetingOrProductSuggestion() {for(String t:List.of("Cảm ơn","Cảm ơn bạn nhé.","Thanks")) {var r=new BotReplyRenderer().render(support.decide(t,raw).orElseThrow());assertThat(r.content()).contains("rất vui");assertThat(r.metadata().suggestedProducts()).isEmpty();}}
    @Test void farewellDoesNotMutateLifecycle() {for(String t:List.of("Tạm biệt","Bye","Hẹn gặp lại")) assertThat(render(t)).contains("hẹn gặp lại");verifyNoInteractions(products);}
    @Test void missingCategoryAndStandaloneSizeClarify() {for(String t:List.of("Tư vấn cho tôi một cái áo.","Size L.")) assertThat(render(t)).contains("loại trang phục");}
    @Test void unknownPolicyDoesNotSuggestConstraintDroppingActions() {var r=new BotReplyRenderer().render(support.decide("Shop có freeship không?",raw).orElseThrow());assertThat(r.content()).contains("chưa có thông tin");assertThat(r.metadata().quickReplies()).isEmpty();}
    @Test void negatedExchangeAndSkuKeepProductPath() {for(String t:List.of("Tôi không cần đổi hàng, tôi chỉ muốn hỏi giá FP-001.","FP-001 có giá bao nhiêu?","So sánh FP-001 FP-002")) assertThat(support.decide(t,raw)).isEmpty();}
    @Test void paymentWithoutPolicyAndDatabaseFailureDiffer() {
        assertThat(render("Shop hỗ trợ thanh toán thế nào?")).contains("chưa có thông tin");
        doReturn(new FaqMatchingService.BusinessPolicy(FaqMatchResult.Outcome.DATABASE_FAILURE,null)).when(faqs).businessPolicy(any());
        assertThat(support.decide("Có COD không?",raw).orElseThrow().reasonCode()).isEqualTo(DecisionResult.ReasonCode.DATABASE_FAILURE);
    }
}
