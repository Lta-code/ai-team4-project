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
                             JsonNode source, JsonNode sizes, JsonNode colors, String material, String description) {
        CatalogAttributes(String accessoryType, String connection, Integer ramGb, Integer storageGb) {
            this(accessoryType, connection, ramGb, storageGb, null, null, null, null, null);
        }
        static CatalogAttributes from(ProductFacts facts) {
            var legacy = facts.attributes();
            var data = facts.catalogSource();
            return new CatalogAttributes(legacy.accessoryType(), legacy.connection(), legacy.ramGb(), legacy.storageGb(),
                    data == null ? null : data.get("source"), data == null ? null : data.get("sizes"),
                    data == null ? null : data.get("colors"), data == null ? null : data.path("material").asText(null),
                    data == null ? null : data.path("description").asText(null));
        }
    }
}
