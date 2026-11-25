package io.github.ltacode.aichatbot.database;

import java.io.InputStream;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Test-only source manifest and read-only PostgreSQL catalog comparison. */
final class CanonicalSchemaManifest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final JsonNode source;

    CanonicalSchemaManifest() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/database/canonical-v1-manifest.json")) {
            source = JSON.readTree(input);
        }
        try (InputStream input = getClass().getResourceAsStream("/db/migration/V1__init_ai_chatbot.sql")) {
            assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.readAllBytes())))
                    .isEqualTo(source.path("sourceSha256").asText());
        }
    }

    List<String> tables() {
        List<String> names = new ArrayList<>();
        source.path("tables").fieldNames().forEachRemaining(names::add);
        return names;
    }

    JsonNode read(Connection connection, String query) throws Exception {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(query)) {
            assertThat(result.next()).isTrue();
            return JSON.readTree(result.getString(1));
        }
    }

    JsonNode snapshot(Connection connection) throws Exception {
        return read(connection, """
                SELECT json_build_object(
                  'tables',(SELECT json_agg(json_build_object('name',c.relname,'owner',pg_get_userbyid(c.relowner)) ORDER BY c.relname)
                    FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind='r'),
                  'columns',(SELECT json_agg(json_build_object('table',c.relname,'name',a.attname,'type',format_type(a.atttypid,a.atttypmod),
                    'notNull',a.attnotnull,'default',pg_get_expr(d.adbin,d.adrelid)) ORDER BY c.relname,a.attnum)
                    FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                    LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
                    WHERE n.nspname='public' AND c.relkind='r' AND a.attnum>0 AND NOT a.attisdropped),
                  'constraints',(SELECT json_agg(json_build_object('table',c.relname,'name',co.conname,'kind',co.contype::text,
                    'columns',(SELECT json_agg(a.attname ORDER BY k.ord) FROM unnest(co.conkey) WITH ORDINALITY k(num,ord)
                      JOIN pg_attribute a ON a.attrelid=co.conrelid AND a.attnum=k.num),
                    'target',rc.relname,'targetColumns',(SELECT json_agg(a.attname ORDER BY k.ord)
                      FROM unnest(co.confkey) WITH ORDINALITY k(num,ord) JOIN pg_attribute a ON a.attrelid=co.confrelid AND a.attnum=k.num),
                    'delete',co.confdeltype::text,'update',co.confupdtype::text,'validated',co.convalidated,
                    'deferrable',co.condeferrable,'expression',pg_get_expr(co.conbin,co.conrelid),
                    'definition',pg_get_constraintdef(co.oid,true)) ORDER BY c.relname,co.conname)
                    FROM pg_constraint co JOIN pg_class c ON c.oid=co.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                    LEFT JOIN pg_class rc ON rc.oid=co.confrelid WHERE n.nspname='public' AND co.contype IN ('p','u','f','c')),
                  'indexes',(SELECT json_agg(json_build_object('name',ic.relname,'table',tc.relname,'unique',i.indisunique,
                    'primary',i.indisprimary,'valid',i.indisvalid,'ready',i.indisready,'method',am.amname,
                    'supportingConstraint',co.conname,'keys',(SELECT json_agg(json_build_object(
                      'expression',pg_get_indexdef(i.indexrelid,k,true),'descending',(i.indoption[k-1]&1)>0,
                      'nullsFirst',(i.indoption[k-1]&2)>0) ORDER BY k) FROM generate_series(1,i.indnkeyatts) k),
                    'predicate',pg_get_expr(i.indpred,i.indrelid),'definition',pg_get_indexdef(i.indexrelid)) ORDER BY ic.relname)
                    FROM pg_index i JOIN pg_class ic ON ic.oid=i.indexrelid JOIN pg_class tc ON tc.oid=i.indrelid
                    JOIN pg_namespace n ON n.oid=tc.relnamespace JOIN pg_am am ON am.oid=ic.relam
                    LEFT JOIN pg_constraint co ON co.conindid=i.indexrelid AND co.contype IN ('p','u') WHERE n.nspname='public'))
                """);
    }

    void verifyTablesAndColumns(Connection connection, JsonNode actual, String owner) throws Exception {
        List<String> names = new ArrayList<>();
        for (JsonNode table : actual.path("tables")) {
            names.add(table.path("name").asText());
            assertThat(table.path("owner").asText()).isEqualTo(owner);
        }
        List<String> expected = new ArrayList<>(tables());
        expected.add("flyway_schema_history");
        assertThat(names).containsExactlyInAnyOrderElementsOf(expected);
        int count = 0;
        for (String table : tables()) {
            List<JsonNode> columns = new ArrayList<>();
            for (JsonNode col : actual.path("columns")) {
                if (col.path("table").asText().equals(table)) columns.add(col);
            }
            JsonNode expectedColumns = source.path("tables").path(table).path("columns");
            assertThat(columns).hasSize(expectedColumns.size());
            for (int position = 0; position < columns.size(); position++) {
                JsonNode want = expectedColumns.get(position);
                JsonNode got = columns.get(position);
                for (String field : List.of("name", "type", "notNull")) {
                    assertThat(got.get(field)).as(table + "." + want.path("name").asText() + ":" + field).isEqualTo(want.get(field));
                }
                if (want.path("default").isNull()) {
                    assertThat(got.path("default").isNull()).isTrue();
                } else {
                    String type = want.path("type").asText();
                    assertThat(plan(connection, "CAST((" + got.path("default").asText() + ") AS " + type + ")", table))
                            .isEqualTo(plan(connection, "CAST((" + want.path("default").asText() + ") AS " + type + ")", table));
                }
                count++;
            }
        }
        assertThat(count).isEqualTo(70);
    }

    void verifyConstraints(Connection connection, JsonNode actual) throws Exception {
        Map<String, Integer> counts = new TreeMap<>();
        for (String table : tables()) {
            Map<String, JsonNode> found = byName(actual.path("constraints"), table);
            JsonNode expected = source.path("tables").path(table).path("constraints");
            assertThat(found).hasSize(expected.size());
            for (JsonNode want : expected) {
                JsonNode got = found.get(want.path("name").asText());
                assertThat(got).as(want.path("name").asText()).isNotNull();
                String kind = want.path("kind").asText();
                assertThat(got.path("kind").asText()).isEqualTo(kind);
                assertThat(got.path("validated").asBoolean()).isTrue();
                assertThat(got.path("deferrable").asBoolean()).isFalse();
                if (kind.equals("c")) {
                    // Let the same PostgreSQL parser normalize casts, IN/ANY and BETWEEN.
                    // EXPLAIN without ANALYZE neither writes data nor executes the expression.
                    assertThat(plan(connection, got.path("expression").asText(), table))
                            .isEqualTo(plan(connection, want.path("expression").asText(), table));
                } else {
                    assertThat(got.path("columns")).isEqualTo(want.path("columns"));
                }
                if (kind.equals("f")) {
                    for (String field : List.of("target", "targetColumns", "delete", "update")) {
                        assertThat(got.path(field)).isEqualTo(want.path(field));
                    }
                }
                counts.merge(kind, 1, Integer::sum);
            }
        }
        assertThat(counts).isEqualTo(Map.of("p", 10, "f", 9, "u", 7, "c", 37));
    }

    void verifyIndexes(Connection connection, JsonNode actual) throws Exception {
        Map<String, JsonNode> business = new TreeMap<>();
        int supporting = 0;
        for (JsonNode index : actual.path("indexes")) {
            if (!tables().contains(index.path("table").asText())) continue;
            assertThat(index.path("valid").asBoolean()).isTrue();
            assertThat(index.path("ready").asBoolean()).isTrue();
            assertThat(index.path("method").asText()).isEqualTo("btree");
            business.put(index.path("name").asText(), index);
            if (!index.path("supportingConstraint").isNull()) supporting++;
        }
        assertThat(business).hasSize(27);
        assertThat(supporting).isEqualTo(17);
        for (JsonNode want : source.path("indexes")) {
            JsonNode got = business.get(want.path("name").asText());
            assertThat(got).isNotNull();
            assertThat(got.path("unique")).isEqualTo(want.path("unique"));
            assertThat(got.path("supportingConstraint").isNull()).isTrue();
            assertThat(got.path("keys").size()).isEqualTo(want.path("keys").size());
            String table = want.path("table").asText();
            for (int k = 0; k < want.path("keys").size(); k++) {
                JsonNode a = got.path("keys").get(k), b = want.path("keys").get(k);
                for (String field : List.of("descending", "nullsFirst")) assertThat(a.path(field)).isEqualTo(b.path(field));
                assertThat(plan(connection, a.path("expression").asText(), table))
                        .isEqualTo(plan(connection, b.path("expression").asText(), table));
            }
            if (want.path("predicate").isNull()) assertThat(got.path("predicate").isNull()).isTrue();
            else assertThat(plan(connection, got.path("predicate").asText(), table))
                    .isEqualTo(plan(connection, want.path("predicate").asText(), table));
        }
    }

    private Map<String, JsonNode> byName(JsonNode rows, String table) {
        Map<String, JsonNode> result = new TreeMap<>();
        for (JsonNode row : rows) if (row.path("table").asText().equals(table)) result.put(row.path("name").asText(), row);
        return result;
    }

    private String plan(Connection connection, String expression, String table) throws Exception {
        JsonNode explain = read(connection, "EXPLAIN (VERBOSE, FORMAT JSON, COSTS OFF) SELECT " + expression + " FROM public." + table);
        return explain.get(0).path("Plan").path("Output").toString();
    }
}
