package io.github.ltacode.aichatbot.product;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class FashionInventoryTest {
    private final ObjectMapper json = new ObjectMapper();
    private ObjectNode attributes(String stock) throws Exception {
        return (ObjectNode) json.readTree("""
                {"fashion":{"colors":["đen","trắng"],"sizes":[{"code":"M"},{"code":"L"}],
                "variants":[{"color":"đen","size":"M","stock_qty":%s},
                {"color":"đen","size":"L","stock_qty":0}]}}
                """.formatted(stock));
    }
    @Test void frozenThirtyTotals180PairsEveryColorAndSize() throws Exception {
        var rows = json.readTree(getClass().getResourceAsStream("/fp12-oracle.json"));
        int pairs = 0;
        for (var p : rows) {
            var attrs = json.createObjectNode().set("fashion",p.get("fashion"));
            var inventory = FashionInventory.read(attrs);
            int total = 0;
            for (var v : p.path("fashion").path("variants")) {
                int stock = v.path("stock_qty").intValue(); total += stock; pairs++;
                assertEquals(stock,inventory.stock(v.path("color").asText(),v.path("size").asText()).quantity());
            }
            assertEquals(total,inventory.stock(null,null).quantity(),p.path("sku").asText());
            for (var color : p.path("fashion").path("colors")) {
                int sum = 0;
                for (var v : p.path("fashion").path("variants")) if (v.path("color").equals(color)) sum+=v.path("stock_qty").intValue();
                assertEquals(sum,inventory.stock(color.asText(),null).quantity());
            }
            for (var size : p.path("fashion").path("sizes")) {
                int sum = 0;
                for (var v : p.path("fashion").path("variants")) if (v.path("size").equals(size.path("code"))) sum+=v.path("stock_qty").intValue();
                assertEquals(sum,inventory.stock(null,size.path("code").asText()).quantity());
            }
        }
        assertEquals(180,pairs);
    }
    @Test void nullMissingPartialZeroAndNonexistentAreDifferent() throws Exception {
        var a = attributes("null");
        var inv = FashionInventory.read(a);
        assertEquals(FashionInventory.Status.UNKNOWN,inv.stock(null,null).status());
        assertEquals(FashionInventory.Status.KNOWN_ZERO,inv.stock("đen","L").status());
        assertEquals(FashionInventory.Status.NOT_FOUND,inv.stock("trắng","L").status());
        ((ObjectNode)a.path("fashion").path("variants").get(0)).remove("stock_qty");
        assertEquals(FashionInventory.Status.UNKNOWN,FashionInventory.read(a).stock(null,null).status());
        assertEquals(FashionInventory.Status.UNKNOWN,FashionInventory.read(json.readTree("{}" )).stock(null,null).status());
        assertEquals(FashionInventory.Status.UNKNOWN,FashionInventory.read(json.readTree("{\"fashion\":{}}" )).stock(null,null).status());
    }
    @Test void invalidDataNeverBecomesKnownStock() throws Exception {
        for (String bad : new String[]{"-1","2147483648","0.5","\"7\"","{}"}) {
            assertEquals(FashionInventory.Status.INVALID_DATA,FashionInventory.read(attributes(bad)).stock(null,null).status());
        }
        var a = attributes("4");
        ((com.fasterxml.jackson.databind.node.ArrayNode)a.path("fashion").path("variants")).add(a.path("fashion").path("variants").get(0));
        assertEquals(FashionInventory.Status.INVALID_DATA,FashionInventory.read(a).stock(null,null).status());
        a = attributes("4"); ((ObjectNode)a.path("fashion").path("variants").get(0)).remove("color");
        assertEquals(FashionInventory.Status.INVALID_DATA,FashionInventory.read(a).stock(null,null).status());
        a = attributes("4"); ((ObjectNode)a.path("fashion").path("variants").get(0)).remove("size");
        assertEquals(FashionInventory.Status.INVALID_DATA,FashionInventory.read(a).stock(null,null).status());
        a = attributes("4"); ((ObjectNode)a.path("fashion")).remove("sizes");
        assertEquals(FashionInventory.Status.INVALID_DATA,FashionInventory.read(a).stock(null,null).status());
        a = attributes("2147483647"); ((ObjectNode)a.path("fashion").path("variants").get(1)).put("stock_qty",1);
        assertEquals(FashionInventory.Status.INVALID_DATA,FashionInventory.read(a).stock(null,null).status());
    }
    @Test void availabilityRequiresVerifiedPositiveStock() throws Exception {
        assertTrue(FashionInventory.read(attributes("4")).stock("đen","M").available());
        assertFalse(FashionInventory.read(attributes("null")).stock("đen","M").available());
        assertFalse(FashionInventory.read(attributes("4")).stock("đen","L").available());
        assertFalse(FashionInventory.read(attributes("4")).stock("trắng","L").available());
        assertFalse(FashionInventory.read(attributes("-1")).stock("đen","M").available());
    }
    @Test void sourceProjectionIsCheckedButNeverCountedTwice() throws Exception {
        var a = attributes("4");
        a.set("source", json.readTree("""
                {"variants":[{"color":"Đen","size":"M","stock_quantity":4},
                             {"color":"Đen","size":"L","stock_quantity":0}]}
                """));
        assertEquals(4,FashionInventory.read(a).stock(null,null).quantity());
        ((ObjectNode)a.path("source").path("variants").get(0)).put("stock_quantity",5);
        assertEquals(FashionInventory.Status.INVALID_DATA,FashionInventory.read(a).stock(null,null).status());
    }
}
