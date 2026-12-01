package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.product.ProductCatalogQuery.AdminRow;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import static io.github.ltacode.aichatbot.product.ProductCatalogQuery.ADMIN_COLUMNS;
import static io.github.ltacode.aichatbot.product.ProductCatalogQuery.LEGACY_PRODUCT;

@Repository
@Profile("(local | test) & !migration")
class AdminProductRepository {
    private final JdbcClient jdbc;

    AdminProductRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<AdminRow> insert(String sku, Map<Field, Object> fields) {
        return jdbc.sql("""
                INSERT INTO public.products AS p (sku, name, category, price, stock_qty, attributes_json, is_active)
                VALUES (:sku, :name, :category, :price, :stock, CAST(:attributes AS jsonb), :active)
                ON CONFLICT ON CONSTRAINT products_sku_key DO NOTHING
                RETURNING
                """ + ADMIN_COLUMNS)
                .param("sku", sku).param("name", fields.get(Field.NAME)).param("category", fields.get(Field.CATEGORY))
                .param("price", fields.get(Field.PRICE)).param("stock", fields.get(Field.STOCK_QTY))
                .param("attributes", fields.getOrDefault(Field.ATTRIBUTES, "{}"))
                .param("active", fields.getOrDefault(Field.ACTIVE, true))
                .query((rs, row) -> ProductCatalogQuery.readAdmin(rs)).optional();
    }

    Optional<AdminRow> lock(UUID id) {
        return jdbc.sql("SELECT " + ADMIN_COLUMNS + " FROM public.products p WHERE p.id = :id AND " + LEGACY_PRODUCT + " FOR NO KEY UPDATE")
                .param("id", id).query((rs, row) -> ProductCatalogQuery.readAdmin(rs)).optional();
    }

    Optional<AdminRow> update(UUID id, Map<Field, Object> fields) {
        var parameters = new HashMap<String, Object>();
        parameters.put("id", id);
        var assignments = new ArrayList<String>();
        var differences = new ArrayList<String>();
        fields.forEach((field, value) -> {
            // Both the column and the value expression are fixed by the field allowlist.
            assignments.add(field.column + " = " + field.expression);
            differences.add("p." + field.column + " IS DISTINCT FROM (" + field.expression + ")");
            parameters.put(field.column, value);
        });
        return jdbc.sql("UPDATE public.products AS p SET " + String.join(", ", assignments) + """
                , updated_at = GREATEST(statement_timestamp(), p.updated_at + INTERVAL '1 microsecond')
                WHERE p.id = :id AND
                """ + LEGACY_PRODUCT + " AND (" + String.join(" OR ", differences) + ") RETURNING " + ADMIN_COLUMNS)
                .params(parameters).query((rs, row) -> ProductCatalogQuery.readAdmin(rs)).optional();
    }

    enum Field {
        NAME("name"), CATEGORY("category"), PRICE("price"), STOCK_QTY("stock_qty"),
        ATTRIBUTES("attributes_json", """
                (p.attributes_json - ARRAY['accessory_type', 'connection', 'ram_gb', 'storage_gb'])
                || CAST(:attributes_json AS jsonb)
                """.strip()), ACTIVE("is_active");

        private final String column;
        private final String expression;

        Field(String column) {
            this(column, ":" + column);
        }

        Field(String column, String expression) {
            this.column = column;
            this.expression = expression;
        }
    }
}
