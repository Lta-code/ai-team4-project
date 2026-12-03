package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
class ProductCatalogService {
    static final int DEFAULT_PAGE_SIZE = 50;
    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_PAGE = 999;
    static final Set<String> FASHION_CATEGORIES = Set.of("ao_thun", "ao_so_mi", "ao_polo", "ao_khoac", "quan_jeans",
            "quan_kaki", "quan_short", "vay", "do_the_thao", "hoodie");

    private final ProductCatalogQuery catalog;

    ProductCatalogService(ProductCatalogQuery catalog) {
        this.catalog = catalog;
    }

    @Transactional(readOnly = true, timeout = 5)
    public CatalogPage list(Filters filters, int page, int pageSize) {
        var rows = catalog.browse(filters, pageSize + 1, (long) page * pageSize);
        var products = rows.stream().limit(pageSize).map(CatalogProduct::from).toList();
        return new CatalogPage(products, page, pageSize, page < MAX_PAGE && rows.size() > pageSize);
    }

    record Filters(String q, String category, BigDecimal minPrice, BigDecimal maxPrice) { }

    record CatalogPage(List<CatalogProduct> products, int page, int pageSize, boolean hasMore) { }

    record CatalogProduct(UUID id, String sku, String name, String category, String price, Integer stockQty,
                          CatalogAttributes attributes) {
        private static CatalogProduct from(ProductFacts facts) {
            return new CatalogProduct(facts.id(), facts.sku(), facts.name(), facts.category(),
                    facts.price() == null ? null : facts.price().toPlainString(), facts.stockQty(),
                    CatalogAttributes.from(facts));
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CatalogAttributes(@JsonProperty("accessory_type") String accessoryType, String connection,
                             @JsonProperty("ram_gb") Integer ramGb, @JsonProperty("storage_gb") Integer storageGb,
                             JsonNode source, JsonNode sizes, JsonNode colors, String material, String description,
                             CatalogInventory inventory) {
        CatalogAttributes(String accessoryType, String connection, Integer ramGb, Integer storageGb) {
            this(accessoryType, connection, ramGb, storageGb, null, null, null, null, null, null);
        }
        static CatalogAttributes from(ProductFacts facts) {
            var legacy = facts.attributes();
            var data = facts.catalogSource();
            var inventory = io.github.ltacode.aichatbot.slot.FashionCriteria.isSku(facts.sku()) ? CatalogInventory.from(facts.inventory()) : null;
            return new CatalogAttributes(legacy.accessoryType(), legacy.connection(), legacy.ramGb(), legacy.storageGb(),
                    data == null ? null : data.get("source"), inventory == null ? data == null ? null : data.get("sizes") : strings(inventory.sizes()),
                    inventory == null ? data == null ? null : data.get("colors") : strings(inventory.colors()),
                    facts.detail("material"), facts.detail("description"), inventory);
        }
        private static JsonNode strings(List<String> values) {
            var node = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
            values.forEach(node::add);
            return node;
        }
    }

    record InventoryVariant(String color, String size, Integer stockQty, FashionInventory.Status status) { }
    record CatalogInventory(FashionInventory.Status status, Integer total, List<String> colors, List<String> sizes,
                            List<InventoryVariant> variants) {
        static CatalogInventory from(FashionInventory inventory) {
            var total = inventory.stock(null, null);
            var facts = inventory.facts();
            return new CatalogInventory(total.status(), total.quantity(),
                    facts == null ? List.of() : facts.colors().stream().sorted().toList(),
                    facts == null ? List.of() : facts.sizes().keySet().stream().sorted().toList(),
                    facts == null ? List.of() : facts.variants().keySet().stream()
                            .sorted(java.util.Comparator.comparing(FashionProductFacts.Pair::color).thenComparing(FashionProductFacts.Pair::size))
                            .map(pair -> { var stock = inventory.stock(pair.color(), pair.size());
                                return new InventoryVariant(pair.color(), pair.size(), stock.quantity(), stock.status()); }).toList());
        }
    }
}
