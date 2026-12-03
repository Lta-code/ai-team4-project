package io.github.ltacode.aichatbot.decision;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.product.*;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.slot.FashionCriteria;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;

class ProductFactsRegressionTest {
    final ObjectMapper json = new ObjectMapper();
    final DecisionEngine engine = new DecisionEngine(new DecisionThreshold(new BigDecimal("0.80")));
    ProductLookupResult resolved(ProductFacts p) {
        return new ProductLookupResult(ProductLookupResult.Outcome.RESOLVED,List.of(p),false,
                List.of(new ProductLookupResult.ReferenceResult(new ProductLookupResult.Reference(ProductLookupResult.ReferenceKind.SKU,p.sku()),
                        ProductLookupResult.Match.EXACT_MATCH,List.of(p),false)),List.of(),List.of());
    }
    @Test void allThirtyProductFactRequestsAreCompleteAndGrounded() throws Exception {
        var rows = json.readTree(getClass().getResourceAsStream("/fp12-oracle.json"));
        for (var row : rows) {
            var attrs = json.createObjectNode(); attrs.set("fashion",row.get("fashion"));
            attrs.put("material",row.path("material").asText());attrs.put("description",row.path("description").asText());
            // Deliberately contradictory legacy aggregate must never replace canonical inventory.
            var p = new ProductFacts(UUID.randomUUID(),row.path("sku").asText(),row.path("name").asText(),row.path("category").asText(),
                    row.path("price").decimalValue(),999,new ProductFacts.Attributes(null,null,null,null),
                    new FashionProductFacts.Match(FashionProductFacts.read(row.get("fashion")),null,null,false),attrs);
            String input = "tên, mã sản phẩm, danh mục, giá, chất liệu, mô tả, size gì, màu gì và còn hàng không";
            var requested = ProductFactRequest.from(input,true,false);
            assertEquals(java.util.Set.of(DecisionResult.ProductFact.NAME, DecisionResult.ProductFact.SKU,
                    DecisionResult.ProductFact.CATEGORY, DecisionResult.ProductFact.PRICE, DecisionResult.ProductFact.MATERIAL,
                    DecisionResult.ProductFact.DESCRIPTION, DecisionResult.ProductFact.FASHION_SIZES,
                    DecisionResult.ProductFact.FASHION_COLORS, DecisionResult.ProductFact.STOCK),java.util.Set.copyOf(requested.facts()));
            var decision = engine.product(Intent.PRODUCT_INFO,requested,resolved(p));
            assertEquals(AUTO_REPLY,decision.decision(),p.sku());
            String reply = new BotReplyRenderer().render(decision).content();
            assertNotNull(reply,p.sku());
            assertTrue(reply.contains(p.detail("material")));assertTrue(reply.contains(p.detail("description")));
            assertTrue(reply.contains("Số lượng tồn ghi nhận: " + p.stockQty()));
        }
    }
    @Test void missingMaterialDoesNotDiscardKnownPriceOrInventAValue() throws Exception {
        var row = json.readTree(getClass().getResourceAsStream("/fp12-oracle.json")).get(0);
        var attrs = json.createObjectNode().set("fashion",row.get("fashion"));
        var p = new ProductFacts(UUID.randomUUID(),"FP-001","Mẫu thử","ao_thun",new BigDecimal("249000"),null,
                new ProductFacts.Attributes(null,null,null,null),new FashionProductFacts.Match(FashionProductFacts.read(row.get("fashion")),null,null,false),attrs);
        var decision=engine.product(Intent.PRODUCT_INFO,ProductFactRequest.from("giá và chất liệu",true,false),resolved(p));
        assertEquals(CLARIFY,decision.decision());
        String reply = new BotReplyRenderer().render(decision).content();
        assertTrue(reply.contains("249000 VND"));assertTrue(reply.contains("Chất liệu: chưa có dữ liệu xác minh"));
        assertFalse(reply.contains("Cotton"));
    }
}
