package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.slot.FashionCriteria;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@Profile("(local | test) & !migration")
final class ProductCatalogQuery {
    List<String> fashionCategories() {
        return jdbc.sql("SELECT DISTINCT category COLLATE \"C\" AS category FROM public.products WHERE is_active IS TRUE "
                + "AND sku ~ '^FP-[0-9]{3}$' AND jsonb_typeof(attributes_json -> 'fashion') = 'object' "
                + "AND category IS NOT NULL ORDER BY category COLLATE \"C\"").query(String.class).list();
    }
    static final int MAX_RESULTS = 20;
    private static final String SPACE_CHARS = "\t\n\013\f\r \u0085\u00a0\u1680"
            + "\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000";
    private static final String ACTIVE_ONLY = "\nWHERE p.is_active IS TRUE\n";
    private static final String NAME_FORM = """
            (normalize(lower(normalize(btrim(regexp_replace(
                translate(%s, :spaceChars, :replacements), ' +', ' ', 'g')), NFC)), NFC) COLLATE "C")
            """.strip();
    private static final String EXACT_NAME = NAME_FORM.formatted("p.name") + " = q.name";
    // Lookup keeps its original scopes; storefront/Admin demo browse the fashion namespace.
    private static final String FASHION_SKU = "'" + FashionCriteria.SKU_PREFIX + "%'";
    static final String LEGACY_PRODUCT = "p.sku NOT LIKE " + FASHION_SKU;
    private static final String FASHION_PRODUCT = "p.sku LIKE " + FASHION_SKU;
    private static final String ESCAPED_NAME = "('%' || replace(replace(replace(q.name, '!', '!!'), '%', '!%'), '_', '!_') || '%')";
    private static final String ELECTRONICS_NAME_EXISTS = """
            EXISTS (
                SELECT 1 FROM public.products n
                WHERE n.is_active IS TRUE AND n.sku NOT LIKE %s
                    AND %s LIKE %s ESCAPE '!'
            )
            """.formatted(FASHION_SKU, NAME_FORM.formatted("n.name"), ESCAPED_NAME).strip();
    private static final String ALIASES = "p.attributes_json -> 'source' -> 'aliases'";
    private static final String EXACT_FASHION_ALIAS = """
            (%s AND jsonb_typeof(p.attributes_json -> 'fashion') = 'object'
                AND EXISTS (
                    SELECT 1 FROM jsonb_array_elements(CASE WHEN jsonb_typeof(%s) = 'array'
                        THEN %s ELSE '[]'::jsonb END) AS a(entry)
                    WHERE jsonb_typeof(a.entry -> 'alias') = 'string' AND %s = q.name
                )
                AND NOT EXISTS (
                    SELECT 1 FROM public.products n
                    WHERE n.is_active IS TRUE AND %s = q.name
                ))
            """.formatted(FASHION_PRODUCT, ALIASES, ALIASES,
                    NAME_FORM.formatted("a.entry ->> 'alias'"), NAME_FORM.formatted("n.name")).strip();
    private static final String NAME_CONDITION = """
            AND (%s OR (
                %s LIKE ('%%' || replace(replace(replace(q.name, '!', '!!'), '%%', '!%%'), '_', '!_') || '%%')
                    ESCAPE '!'
                AND NOT EXISTS (
                    SELECT 1 FROM public.products n
                    WHERE n.is_active IS TRUE AND %s = q.name AND n.sku %s %s
                )
            ))
            """;
    private static final String FACT_COLUMNS = """
            p.id, p.sku, p.name, p.category, p.price, p.stock_qty,
              CASE WHEN jsonb_typeof(p.attributes_json -> 'accessory_type') = 'string'
                THEN p.attributes_json ->> 'accessory_type' END AS accessory_type,
              CASE WHEN jsonb_typeof(p.attributes_json -> 'connection') = 'string'
                THEN p.attributes_json ->> 'connection' END AS connection,
              CASE WHEN jsonb_typeof(p.attributes_json -> 'ram_gb') = 'number'
                THEN CAST(p.attributes_json ->> 'ram_gb' AS numeric) END AS ram_gb,
              CASE WHEN jsonb_typeof(p.attributes_json -> 'storage_gb') = 'number'
                THEN CAST(p.attributes_json ->> 'storage_gb' AS numeric) END AS storage_gb
            """.stripTrailing();
    private static final String CATALOG_COLUMNS = FACT_COLUMNS + ", p.attributes_json AS catalog_source";
    static final String ADMIN_COLUMNS = CATALOG_COLUMNS + ", p.is_active, p.created_at, p.updated_at";

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private final JdbcClient jdbc;

    ProductCatalogQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<String> verifiedLegacySkus(String legacy) {
        return jdbc.sql("""
                SELECT p.sku FROM public.products p WHERE p.is_active IS TRUE AND p.sku LIKE 'FP-%'
                AND p.attributes_json #>> '{source,product,product_id}' = :legacy ORDER BY p.sku LIMIT 2
                """).param("legacy", legacy).query(String.class).list();
    }

    List<String> fashionReferences() {
        return jdbc.sql("""
                SELECT p.name AS reference FROM public.products p
                WHERE p.is_active IS TRUE AND p.sku LIKE 'FP-%'
                UNION
                SELECT a.entry ->> 'alias' AS reference FROM public.products p
                CROSS JOIN LATERAL jsonb_array_elements(CASE
                    WHEN jsonb_typeof(p.attributes_json #> '{source,aliases}') = 'array'
                    THEN p.attributes_json #> '{source,aliases}' ELSE '[]'::jsonb END) a(entry)
                WHERE p.is_active IS TRUE AND p.sku LIKE 'FP-%'
                    AND jsonb_typeof(a.entry -> 'alias') = 'string'
                """).query(String.class).list();
    }

    Rows find(ProductLookupCriteria criteria, String sku, String name) {
        var fashion = criteria.fashion();
        boolean fashionScope = fashion.requested() || FashionCriteria.isSku(sku);
        boolean allowAlias = name != null && (sku == null || FashionCriteria.isSku(sku))
                && !hasElectronicsFilter(criteria);
        String exactReference = allowAlias ? "(" + EXACT_NAME + " OR " + EXACT_FASHION_ALIAS + ")" : EXACT_NAME;
        var sql = new StringBuilder("SELECT ").append(CATALOG_COLUMNS)
                .append(", CASE WHEN ").append(FASHION_PRODUCT)
                .append(" THEN p.attributes_json -> 'fashion' END AS fashion_json");
        var parameters = new HashMap<String, Object>();
        if (name != null) {
            sql.append(", (").append(exactReference).append(") AS exact_name")
                    .append("\nFROM public.products p CROSS JOIN (SELECT ")
                    .append(NAME_FORM.formatted("CAST(:name AS text)")).append(" AS name) q");
            parameters.put("name", name);
            bindSpaces(parameters);
        } else {
            sql.append(", false AS exact_name\nFROM public.products p");
        }
        sql.append(ACTIVE_ONLY);
        sql.append("AND ").append(lookupScope(criteria, sku, name, fashionScope, exactReference)).append('\n');
        if (fashionScope) {
            sql.append("AND jsonb_typeof(p.attributes_json -> 'fashion') = 'object'\n");
            addFashionFilters(sql, parameters, fashion, criteria.availableOnly());
        }
        if (sku != null) {
            add(sql, parameters, "AND p.sku = :sku", "sku", sku);
        }
        if (name != null) {
            sql.append(sku == null
                    ? NAME_CONDITION.formatted(exactReference, NAME_FORM.formatted("p.name"),
                            NAME_FORM.formatted("n.name"), fashionScope ? "LIKE" : "NOT LIKE", FASHION_SKU)
                    : "AND " + exactReference + "\n");
        }
        if (criteria.category() != null) {
            add(sql, parameters, "AND p.category = :category", "category", criteria.category().catalogValue());
        }
        var attributes = criteria.attributes();
        add(sql, parameters, "AND p.attributes_json -> 'accessory_type' = to_jsonb(CAST(:accessory AS text))",
                "accessory", attributes.accessoryType());
        add(sql, parameters, "AND p.attributes_json -> 'connection' = to_jsonb(CAST(:connection AS text))",
                "connection", attributes.connection());
        add(sql, parameters, "AND p.attributes_json -> 'ram_gb' = to_jsonb(CAST(:ram AS integer))", "ram", attributes.ramGb());
        add(sql, parameters, "AND p.attributes_json -> 'storage_gb' = to_jsonb(CAST(:storage AS integer))",
                "storage", attributes.storageGb());
        addPrice(sql, parameters, criteria.price().lower(), "low");
        addPrice(sql, parameters, criteria.price().upper(), "high");
        sql.append(allowAlias ? "ORDER BY exact_name DESC, " : "ORDER BY ")
                .append("p.sku COLLATE \"C\", p.id LIMIT :limit");
        parameters.put("limit", MAX_RESULTS + 1);

        List<Row> rows = jdbc.sql(sql.toString()).params(parameters)
                .query((rs, row) -> new Row(readLookupFacts(rs, fashion), rs.getBoolean("exact_name"))).list();
        boolean exact = !rows.isEmpty() && (sku != null || rows.getFirst().exactName());
        // Exact references outrank substring candidates. The SQL limit is applied after this priority sort.
        var matches = exact && allowAlias && sku == null ? rows.stream().takeWhile(Row::exactName).toList() : rows;
        return new Rows(matches.stream().limit(MAX_RESULTS).map(Row::product).toList(),
                matches.size() > MAX_RESULTS, exact);
    }

    private static String lookupScope(ProductLookupCriteria criteria, String sku, String name,
                                      boolean fashionScope, String exactReference) {
        if (fashionScope) {
            return FASHION_PRODUCT;
        }
        if (sku != null || name == null || hasElectronicsFilter(criteria)) {
            return LEGACY_PRODUCT;
        }
        // A bare reference may resolve Fashion only when the existing electronics catalog has no name candidate.
        return "(" + LEGACY_PRODUCT + " OR (" + exactReference + " AND NOT " + ELECTRONICS_NAME_EXISTS + "))";
    }

    private static boolean hasElectronicsFilter(ProductLookupCriteria criteria) {
        var attributes = criteria.attributes();
        return criteria.category() != null || attributes.accessoryType() != null || attributes.connection() != null
                || attributes.ramGb() != null || attributes.storageGb() != null;
    }

    private static void addFashionFilters(StringBuilder sql, Map<String, Object> params, FashionCriteria criteria,
                                          boolean availableOnly) {
        add(sql, params, "AND p.category = :fashionCategory", "fashionCategory", criteria.category());
        if (!criteria.categoryGroup().isEmpty()) {
            sql.append("AND p.category IN (:fashionCategories)\n");
            params.put("fashionCategories", criteria.categoryGroup());
        }
        add(sql, params, "AND lower(p.attributes_json #>> '{source,product,gender_target}') = :fashionGender",
                "fashionGender", criteria.gender());
        add(sql, params, "AND (p.attributes_json -> 'fashion' -> 'colors') @> jsonb_build_array(CAST(:fashionColor AS text))",
                "fashionColor", criteria.color());
        if (criteria.size() == null && !criteria.fitRequested() && !availableOnly) {
            return;
        }

        sql.append("AND EXISTS (SELECT 1 FROM ").append(fashionArray("sizes"))
                .append(" AS s(entry) WHERE jsonb_typeof(s.entry -> 'code') = 'string'\n");
        add(sql, params, "AND s.entry -> 'code' = to_jsonb(CAST(:fashionSize AS text))", "fashionSize", criteria.size());
        if (criteria.fitRequested()) {
            addFitRange(sql, params, "height_cm", "fashionHeight", criteria.heightCm());
            addFitRange(sql, params, "weight_kg", "fashionWeight", criteria.weightKg());
        }
        if (criteria.color() != null || availableOnly) {
            sql.append("AND EXISTS (SELECT 1 FROM ").append(fashionArray("variants"))
                    .append(" AS v(entry) WHERE v.entry -> 'size' = s.entry -> 'code'");
            add(sql, params, "AND v.entry -> 'color' = to_jsonb(CAST(:fashionColor AS text))", "fashionColor", criteria.color());
            if (availableOnly) {
                sql.append(" AND jsonb_typeof(v.entry -> 'stock_qty') = 'number'")
                        .append(" AND v.entry -> 'stock_qty' > '0'::jsonb");
            }
            sql.append(")\n");
        }
        sql.append(")\n");
    }

    private static void addFitRange(StringBuilder sql, Map<String, Object> params, String key, String param,
                                    BigDecimal value) {
        // Compare JSON numbers after checking their types, so arbitrary stored JSON never needs a cast.
        String field = "s.entry -> '" + key + "'";
        sql.append("AND jsonb_typeof(").append(field).append(" -> 'min') = 'number'")
                .append(" AND jsonb_typeof(").append(field).append(" -> 'max') = 'number'")
                .append(" AND ").append(field).append(" -> 'min' <= to_jsonb(CAST(:").append(param)
                .append(" AS numeric)) AND ").append(field).append(" -> 'max' >= to_jsonb(CAST(:")
                .append(param).append(" AS numeric))\n");
        params.put(param, value);
    }

    private static String fashionArray(String key) {
        String field = "p.attributes_json -> 'fashion' -> '" + key + "'";
        return "jsonb_array_elements(CASE WHEN jsonb_typeof(" + field + ") = 'array' THEN " + field
                + " ELSE '[]'::jsonb END)";
    }

    List<ProductFacts> browse(ProductCatalogService.Filters filters, int limit, long offset) {
        var sql = new StringBuilder("SELECT ").append(CATALOG_COLUMNS);
        var parameters = browseFilters(sql, filters.q(), filters.category(), true);
        add(sql, parameters, "AND p.price >= :minPrice", "minPrice", filters.minPrice());
        add(sql, parameters, "AND p.price <= :maxPrice", "maxPrice", filters.maxPrice());
        return page(sql, parameters, limit, offset).query((rs, row) -> readCatalogFacts(rs)).list();
    }

    List<AdminRow> browseAdmin(String search, String category, Boolean active, int limit, long offset) {
        var sql = new StringBuilder("SELECT ").append(ADMIN_COLUMNS);
        var parameters = browseFilters(sql, search, category, active);
        return page(sql, parameters, limit, offset).query((rs, row) -> readAdmin(rs)).list();
    }

    private static Map<String, Object> browseFilters(StringBuilder sql, String search, String category, Boolean active) {
        sql.append("\nFROM public.products p");
        var parameters = new HashMap<String, Object>();
        if (search != null) {
            sql.append(" CROSS JOIN (SELECT ").append(NAME_FORM.formatted("CAST(:search AS text)"))
                    .append(" AS needle) q");
            parameters.put("search", search);
            bindSpaces(parameters);
        }
        sql.append(active == null ? "\nWHERE TRUE\n" : active ? ACTIVE_ONLY : "\nWHERE p.is_active IS FALSE\n");
        sql.append("AND ").append(FASHION_PRODUCT).append('\n');
        if (search != null) {
            sql.append("""
                    AND (strpos(%s, q.needle) > 0 OR strpos(%s, q.needle) > 0)
                    """.formatted(NAME_FORM.formatted("p.name"), NAME_FORM.formatted("p.sku")));
        }
        add(sql, parameters, "AND p.category = :category", "category", category);
        return parameters;
    }

    private JdbcClient.StatementSpec page(StringBuilder sql, Map<String, Object> parameters, int limit, long offset) {
        sql.append("ORDER BY p.created_at ASC, p.id ASC LIMIT :limit OFFSET :offset");
        parameters.put("limit", limit);
        parameters.put("offset", offset);
        return jdbc.sql(sql.toString()).params(parameters);
    }

    private static void bindSpaces(Map<String, Object> parameters) {
        parameters.put("spaceChars", SPACE_CHARS);
        parameters.put("replacements", " ".repeat(SPACE_CHARS.length()));
    }

    private static void addPrice(StringBuilder sql, Map<String, Object> params, Price price, String parameter) {
        if (price == null) {
            return;
        }
        String operator = switch (price.comparison()) {
            case LT -> "<";
            case LTE -> "<=";
            case GT -> ">";
            case GTE -> ">=";
            case AMOUNT_ONLY -> throw new IllegalArgumentException("Expected price bound");
        };
        add(sql, params, "AND p.price " + operator + " :" + parameter, parameter, price.vnd());
    }

    private static void add(StringBuilder sql, Map<String, Object> params, String clause, String key, Object value) {
        if (value != null) {
            sql.append(clause).append('\n');
            params.put(key, value);
        }
    }

    private static ProductFacts readFacts(ResultSet rs) throws SQLException {
        var attributes = new ProductFacts.Attributes(rs.getString("accessory_type"), rs.getString("connection"),
                positiveInteger(rs.getBigDecimal("ram_gb")), positiveInteger(rs.getBigDecimal("storage_gb")));
        return new ProductFacts(rs.getObject("id", UUID.class), rs.getString("sku"), rs.getString("name"),
                rs.getString("category"), rs.getBigDecimal("price"), rs.getObject("stock_qty", Integer.class), attributes);
    }

    private static ProductFacts readLookupFacts(ResultSet rs, FashionCriteria criteria) throws SQLException {
        var row = readFacts(rs);
        if (!row.sku().startsWith(FashionCriteria.SKU_PREFIX)) {
            return row;
        }
        try {
            String source = rs.getString("fashion_json");
            if (source == null) {
                throw new IllegalArgumentException("Missing fashion attributes");
            }
            var fashion = FashionProductFacts.read(JSON.readTree(source)).match(criteria);
            String attributes = rs.getString("catalog_source");
            var data = attributes == null ? null : JSON.readTree(attributes);
            if (data != null && FashionInventory.read(data).status() == FashionInventory.Status.INVALID_DATA)
                throw new IllegalArgumentException("Invalid inventory projection");
            return new ProductFacts(row.id(), row.sku(), row.name(), row.category(), row.price(), row.stockQty(),
                    row.attributes(), fashion, data);
        } catch (JsonProcessingException | IllegalArgumentException invalid) {
            throw new DataRetrievalFailureException("Invalid fashion lookup facts");
        }
    }

    static AdminRow readAdmin(ResultSet rs) throws SQLException {
        return new AdminRow(readCatalogFacts(rs), rs.getBoolean("is_active"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    private static ProductFacts readCatalogFacts(ResultSet rs) throws SQLException {
        var facts = readFacts(rs);
        String source = rs.getString("catalog_source");
        try {
            return new ProductFacts(facts.id(), facts.sku(), facts.name(), facts.category(), facts.price(), facts.stockQty(),
                    facts.attributes(), null, source == null ? null : JSON.readTree(source));
        } catch (JsonProcessingException invalid) {
            throw new DataRetrievalFailureException("Invalid catalog source", invalid);
        }
    }

    private static Integer positiveInteger(BigDecimal value) {
        if (value == null || value.signum() <= 0 || value.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
            return null;
        }
        try {
            return value.intValueExact();
        } catch (ArithmeticException invalidStoredValue) {
            return null;
        }
    }

    record Rows(List<ProductFacts> products, boolean truncated, boolean exact) { }

    record AdminRow(ProductFacts facts, boolean active, Instant createdAt, Instant updatedAt) { }

    private record Row(ProductFacts product, boolean exactName) { }
}
