package io.github.ltacode.aichatbot.product;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class AdminInventoryConsistencyTest {
    @Test void existingAdminCannotContradictVariantStock() {
        assertThrows(AdminProductService.Rejected.class, () -> AdminProductService.validateStock("FP-001",80,Map.of(AdminProductRepository.Field.STOCK_QTY,81)));
        assertDoesNotThrow(() -> AdminProductService.validateStock("FP-001",80,Map.of(AdminProductRepository.Field.STOCK_QTY,80)));
        assertThrows(AdminProductService.Rejected.class, () -> AdminProductService.validateStock("FP-001",null,Map.of(AdminProductRepository.Field.STOCK_QTY,0)));
        assertDoesNotThrow(() -> AdminProductService.validateStock("SP-001",null,Map.of(AdminProductRepository.Field.STOCK_QTY,80)));
    }
    @Test void productRowAloneCannotProveFashionStockAndMissingFactsCannotOverwriteCanonicalOptions() throws Exception {
        var p = new ProductFacts(java.util.UUID.randomUUID(),"FP-001","Mẫu thử","ao_thun",java.math.BigDecimal.TEN,999,
                new ProductFacts.Attributes(null,null,null,null));
        assertNull(p.stockQty());
        var json=new com.fasterxml.jackson.databind.ObjectMapper();
        var row=json.readTree(getClass().getResourceAsStream("/fp12-oracle.json")).get(0);
        var attrs=json.createObjectNode();attrs.set("fashion",row.get("fashion"));
        p=new ProductFacts(p.id(),p.sku(),p.name(),p.category(),p.price(),999,p.attributes(),null,attrs);
        final var current=p;
        assertThrows(AdminProductService.Rejected.class, () -> AdminProductService.validateAttributes(current,
                Map.of(AdminProductRepository.Field.ATTRIBUTES,"{\"sizes\":[\"XXXXL\"]}")));
        assertDoesNotThrow(() -> AdminProductService.validateAttributes(current,
                Map.of(AdminProductRepository.Field.ATTRIBUTES,"{\"material\":\"Cotton cập nhật\"}")));
        var view=ProductCatalogService.CatalogAttributes.from(current);
        assertEquals(current.stockQty(),view.inventory().total());
        assertEquals(java.util.Set.copyOf(current.inventory().facts().colors()),
                new java.util.HashSet<>(view.inventory().colors()));
    }
}
