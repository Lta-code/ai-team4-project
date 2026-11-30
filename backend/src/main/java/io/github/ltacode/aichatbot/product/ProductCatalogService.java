package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
class ProductCatalogService {
    static final int DEFAULT_PAGE_SIZE = 50;
    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_PAGE = 999;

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
            var attributes = facts.attributes();
            return new CatalogProduct(facts.id(), facts.sku(), facts.name(), facts.category(),
                    facts.price() == null ? null : facts.price().toPlainString(), facts.stockQty(),
                    new CatalogAttributes(attributes.accessoryType(), attributes.connection(), attributes.ramGb(),
                            attributes.storageGb()));
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CatalogAttributes(@JsonProperty("accessory_type") String accessoryType, String connection,
                             @JsonProperty("ram_gb") Integer ramGb, @JsonProperty("storage_gb") Integer storageGb) { }
}
