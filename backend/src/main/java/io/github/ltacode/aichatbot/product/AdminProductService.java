package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.product.AdminProductRepository.Field;
import io.github.ltacode.aichatbot.product.ProductCatalogQuery.AdminRow;
import io.github.ltacode.aichatbot.product.ProductCatalogService.CatalogAttributes;
import io.github.ltacode.aichatbot.staff.StaffAccountLock;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
class AdminProductService {
    private final ProductCatalogQuery catalog;
    private final AdminProductRepository products;
    private final StaffAccountLock accounts;

    AdminProductService(ProductCatalogQuery catalog, AdminProductRepository products, StaffAccountLock accounts) {
        this.catalog = catalog;
        this.products = products;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true, timeout = 5)
    public ProductPage list(String search, String category, Boolean active, int page, int pageSize) {
        var rows = catalog.browseAdmin(search, category, active, pageSize + 1, (long) page * pageSize);
        return new ProductPage(rows.stream().limit(pageSize).map(AdminProduct::from).toList(), page, pageSize,
                page < ProductCatalogService.MAX_PAGE && rows.size() > pageSize);
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public AdminProduct create(StaffPrincipal principal, String sku, Map<Field, Object> fields) {
        requireAdmin(principal);
        validateStock(sku, null, fields);
        return products.insert(sku, fields).map(AdminProduct::from)
                .orElseThrow(() -> new Rejected(Reason.DUPLICATE_SKU));
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public AdminProduct patch(StaffPrincipal principal, UUID id, Map<Field, Object> fields) {
        requireAdmin(principal);
        var current = products.lock(id).orElseThrow(() -> new Rejected(Reason.NOT_FOUND));
        validateStock(current.facts().sku(), current.facts().stockQty(), fields);
        validateAttributes(current.facts(), fields);
        return AdminProduct.from(products.update(id, fields).orElse(current));
    }

    private void requireAdmin(StaffPrincipal principal) {
        var access = accounts.lockAdmin(principal.staffId());
        if (access == StaffAccountLock.Access.UNAUTHENTICATED) {
            throw new Rejected(Reason.UNAUTHENTICATED);
        }
        if (access != StaffAccountLock.Access.ADMIN) {
            throw new Rejected(Reason.FORBIDDEN);
        }
    }

    record ProductPage(List<AdminProduct> products, int page, int pageSize, boolean hasMore) { }

    record AdminProduct(UUID id, String sku, String name, String category, String price, Integer stockQty,
                        CatalogAttributes attributes, boolean isActive, Instant createdAt, Instant updatedAt) {
        private static AdminProduct from(AdminRow row) {
            var facts = row.facts();
            return new AdminProduct(facts.id(), facts.sku(), facts.name(), facts.category(),
                    facts.price() == null ? null : facts.price().toPlainString(), facts.stockQty(),
                    CatalogAttributes.from(facts), row.active(), row.createdAt(), row.updatedAt());
        }
    }

    static void validateStock(String sku, Integer canonical, Map<Field, Object> fields) {
        if (io.github.ltacode.aichatbot.slot.FashionCriteria.isSku(sku) && fields.get(Field.STOCK_QTY) != null
                && !fields.get(Field.STOCK_QTY).equals(canonical)) throw new Rejected(Reason.INVENTORY_CONFLICT);
    }

    static void validateAttributes(ProductFacts current, Map<Field,Object> fields) {
        if (!io.github.ltacode.aichatbot.slot.FashionCriteria.isSku(current.sku()) || !fields.containsKey(Field.ATTRIBUTES)) return;
        try {
            var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree((String)fields.get(Field.ATTRIBUTES));
            var facts = current.inventory().facts();
            for (String key : List.of("colors","sizes")) {
                if (!node.has(key)) continue;
                var values = new java.util.HashSet<String>();
                node.path(key).forEach(v -> values.add(io.github.ltacode.aichatbot.text.CustomerText.normalize(v.asText())));
                var canonical = facts == null ? java.util.Set.<String>of() : key.equals("colors") ? facts.colors()
                        : facts.sizes().keySet().stream().map(io.github.ltacode.aichatbot.text.CustomerText::normalize).collect(java.util.stream.Collectors.toSet());
                if (!values.equals(canonical)) throw new Rejected(Reason.INVENTORY_CONFLICT);
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
            throw new Rejected(Reason.INVENTORY_CONFLICT);
        }
    }

    enum Reason { UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, DUPLICATE_SKU, INVENTORY_CONFLICT }

    static final class Rejected extends RuntimeException {
        final Reason reason;

        private Rejected(Reason reason) {
            this.reason = reason;
        }
    }
}
