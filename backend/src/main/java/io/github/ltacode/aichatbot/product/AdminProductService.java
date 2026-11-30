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
        return products.insert(sku, fields).map(AdminProduct::from)
                .orElseThrow(() -> new Rejected(Reason.DUPLICATE_SKU));
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public AdminProduct patch(StaffPrincipal principal, UUID id, Map<Field, Object> fields) {
        requireAdmin(principal);
        var current = products.lock(id).orElseThrow(() -> new Rejected(Reason.NOT_FOUND));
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
            var attributes = facts.attributes();
            return new AdminProduct(facts.id(), facts.sku(), facts.name(), facts.category(),
                    facts.price() == null ? null : facts.price().toPlainString(), facts.stockQty(),
                    new CatalogAttributes(attributes.accessoryType(), attributes.connection(), attributes.ramGb(),
                            attributes.storageGb()), row.active(), row.createdAt(), row.updatedAt());
        }
    }

    enum Reason { UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, DUPLICATE_SKU }

    static final class Rejected extends RuntimeException {
        final Reason reason;

        private Rejected(Reason reason) {
            this.reason = reason;
        }
    }
}
