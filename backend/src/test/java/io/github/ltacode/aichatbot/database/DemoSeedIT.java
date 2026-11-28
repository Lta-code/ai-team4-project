package io.github.ltacode.aichatbot.database;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.ltacode.aichatbot.faq.Faq;
import io.github.ltacode.aichatbot.faq.FaqRepository;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.product.Product;
import io.github.ltacode.aichatbot.product.ProductRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Savepoint;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoSeedIT {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper mapper;
    @Autowired private Environment environment;
    @Autowired private ProductRepository products;
    @Autowired private FaqRepository faqs;
    @PersistenceContext private EntityManager entityManager;

    private String core;
    private final Map<String, Long> baseline = new LinkedHashMap<>();

    @BeforeAll
    void loadActualArtifactAndCaptureAuthorizedBaseline() throws Exception {
        core = Files.readString(Path.of("scripts/seed/apply-demo-seed.sql"), StandardCharsets.UTF_8);
        guard();
        JsonNode manifest = mapper.readTree(getClass().getResourceAsStream("/database/canonical-v1-manifest.json"));
        manifest.path("tables").fieldNames().forEachRemaining(table ->
                baseline.put(table, jdbc.queryForObject("SELECT count(*) FROM public." + table, Long.class)));
        assertThat(baseline.values()).allMatch(count -> count == 0L);
    }

    @BeforeEach
    void guardEveryTestTransaction() {
        guard();
    }

    private void guard() {
        assertThat(environment.getRequiredProperty("DB_URL"))
                .isEqualTo("jdbc:postgresql://127.0.0.1:5432/ai_chatbot_test");
        assertThat(environment.getRequiredProperty("DB_USERNAME")).isEqualTo("ai_chatbot_test_app");
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("ai_chatbot_test");
        assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo("ai_chatbot_test_app");
        assertThat(jdbc.queryForObject("SELECT session_user", String.class)).isEqualTo("ai_chatbot_test_app");
    }

    @AfterTransaction
    void allFixturesRolledBackWithoutDeleteOrTruncate() {
        baseline.forEach((table, count) ->
                assertThat(jdbc.queryForObject("SELECT count(*) FROM public." + table, Long.class)).isEqualTo(count));
    }

    @Test
    void firstRunReadBackEveryBusinessFieldAndExactRerunPreserveIdsAndTimestamps() throws Exception {
        ObjectNode input = fixture();
        jdbc.update("INSERT INTO public.products(sku,name,is_active) VALUES ('BE10-UNRELATED','Unrelated fixture',false)");
        jdbc.update("INSERT INTO public.faqs(intent_code,subtopic,question,answer_template,is_active)"
                + " VALUES ('OTHER','BE10_UNRELATED','Unrelated fixture','Unrelated fixture',false)");
        JsonNode unrelated = snapshot();

        assertCounts(run(input), 3, 0, 3, 0);
        assertPersisted(input);
        JsonNode first = snapshot();
        assertThat(first.path("products").size()).isEqualTo(4);
        assertThat(first.path("faqs").size()).isEqualTo(4);
        assertThat(first.path("products")).contains(unrelated.path("products").get(0));
        assertThat(first.path("faqs")).contains(unrelated.path("faqs").get(0));

        assertCounts(run(input), 0, 3, 0, 3);
        assertThat(snapshot()).isEqualTo(first); // Includes UUIDs and every generated timestamp.
        assertPersisted(input);
    }

    @Test
    void bundledDatasetReadsBackThroughRepositoriesAndRerunsWithoutChanges() throws Exception {
        ObjectNode input = demoDataset();
        assertThat(input.path("products").size()).isEqualTo(28);
        assertThat(input.path("faqs").size()).isEqualTo(36);
        assertThat(input.path("products")).allSatisfy(row -> {
            assertThat(row.path("stock_qty").isNull()).isTrue();
            assertThat(row.path("is_active").asBoolean()).isTrue();
        });
        assertThat(input.path("faqs")).allSatisfy(row -> {
            assertThat(row.path("is_active").asBoolean()).isTrue();
            assertThat(row.path("answer_template").asText()).doesNotContain("{{", "}}");
        });

        assertDemoCounts(run(input), true);
        assertPersisted(input);
        JsonNode first = snapshot();
        assertDemoCounts(run(input), false);
        assertThat(snapshot()).isEqualTo(first);
    }

    @Test
    void bundledDatasetConflictInLastFaqRollsBackProductsAndEarlierFaqs() throws Exception {
        ObjectNode input = demoDataset();
        JsonNode lastFaq = input.path("faqs").get(35);
        jdbc.update("""
                INSERT INTO public.faqs(id,intent_code,subtopic,question,answer_template,is_active)
                VALUES (?,?,?,?,?,true)
                """, UUID.fromString(lastFaq.path("id").asText()), lastFaq.path("intent_code").asText(),
                lastFaq.path("subtopic").asText(), lastFaq.path("question").asText(), "Existing conflicting answer");
        JsonNode before = snapshot();
        SQLException error = rejected(input.toString(), "BE10_FAQ_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).contains("field=answer_template", "products_inserted_before_failure=28");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void exactDecimalsNullZeroNestedJsonAndVietnameseRoundTripThroughRepositories() throws Exception {
        ObjectNode input = fixture();
        product(input, 0).putNull("price").putNull("stock_qty").putNull("category");
        product(input, 0).put("name", "Tai nghe 'Demo' – tiếng Việt");
        faq(input, 0).put("answer_template", "Synthetic fixture 'quoted'; SELECT 1; -- giữ nguyên văn bản");
        product(input, 1).put("price", BigDecimal.ZERO).put("stock_qty", 0);
        product(input, 1).set("attributes_json", mapper.readTree(
                "{\"màu\":\"trắng\",\"nested\":{\"tags\":[\"âm thanh\",\"demo\"],\"available\":true}}"));
        product(input, 2).put("price", new BigDecimal("9999999999.99")).put("stock_qty", 2147483647);
        assertCounts(run(input), 3, 0, 3, 0);
        assertPersisted(input);
        entityManager.clear();
        assertThat(products.findBySku("DEMO-HEADPHONE-01").orElseThrow().getPrice()).isNull();
        assertThat(products.findBySku("DEMO-HEADPHONE-01").orElseThrow().getStockQty()).isNull();
        assertThat(products.findBySku("DEMO-HEADPHONE-02").orElseThrow().getPrice()).isEqualByComparingTo("0.00");
        assertThat(products.findBySku("DEMO-HEADPHONE-02").orElseThrow().getStockQty()).isZero();
    }

    @Test
    void jsonbSemanticEqualityIgnoresObjectKeyOrderAndNumericScale() throws Exception {
        ObjectNode input = fixture();
        run(input);
        JsonNode before = snapshot();
        product(input, 0).set("attributes_json", mapper.readTree("{\"color\":\"black\",\"connection\":\"bluetooth\"}"));
        product(input, 0).put("price", new BigDecimal("249000.00"));
        assertCounts(run(input), 0, 3, 0, 3);
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name","category","price","stock_qty","attributes_json","is_active","id"})
    void conflictingProductFailsWithIdentityAndFieldWithoutOverwrite(String field) throws Exception {
        ObjectNode input = fixture();
        run(input);
        JsonNode before = snapshot();
        ObjectNode row = product(input, 0);
        switch (field) {
            case "price" -> row.put(field, new BigDecimal("249001.00"));
            case "stock_qty" -> row.put(field, 13);
            case "attributes_json" -> row.set(field, mapper.readTree("{\"connection\":\"different\"}"));
            case "is_active" -> row.put(field, false);
            case "id" -> row.put(field, UUID.randomUUID().toString());
            default -> row.put(field, "Different fixture value");
        }
        SQLException error = rejected(input.toString(), "BE10_PRODUCT_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).contains("sku=DEMO-HEADPHONE-01", "field=" + field);
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"question","answer_template","intent_code","subtopic","is_active"})
    void conflictingFaqFailsWithoutChangingStoredRow(String field) throws Exception {
        ObjectNode input = fixture();
        run(input);
        JsonNode before = snapshot();
        ObjectNode row = faq(input, 0);
        if (field.equals("is_active")) row.put(field, false);
        else row.put(field, field.equals("intent_code") ? "RETURN_POLICY" : "Different fixture value");
        SQLException error = rejected(input.toString(), "BE10_FAQ_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).contains("id=" + row.path("id").asText(), "field=" + field);
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void inactiveRowsSkipExactlyRemainInvisibleAndCannotBeReactivatedOrBypassed() throws Exception {
        ObjectNode input = fixture();
        product(input, 0).put("is_active", false);
        faq(input, 0).put("is_active", false);
        run(input);
        JsonNode before = snapshot();
        assertCounts(run(input), 0, 3, 0, 3);
        entityManager.clear();
        assertThat(products.findBySkuAndActiveTrue("DEMO-HEADPHONE-01")).isEmpty();
        assertThat(faqs.findByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "SHIPPING_FEE")).isEmpty();

        ObjectNode changed = input.deepCopy();
        product(changed, 0).put("is_active", true);
        rejected(changed.toString(), "BE10_PRODUCT_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        changed = input.deepCopy();
        faq(changed, 0).put("is_active", true);
        rejected(changed.toString(), "BE10_FAQ_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        faq(changed, 0).put("id", UUID.randomUUID().toString());
        SQLException error = rejected(changed.toString(), "BE10_FAQ_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).contains("field=pair_identity");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void multipleInactiveFaqCandidatesAreAmbiguousInsteadOfChoosingFirst() throws Exception {
        insertFaq(UUID.randomUUID(), "Inactive fixture A", false);
        insertFaq(UUID.randomUUID(), "Inactive fixture B", false);
        JsonNode before = snapshot();
        SQLException error = rejected(fixture().toString(), "BE10_FAQ_AMBIGUOUS", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).contains("intent=SHIPPING_POLICY", "subtopic=SHIPPING_FEE");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void lateFaqFailureAfterThreeProductInsertsRollsBackEntireAttemptAndPreservesExistingRows() throws Exception {
        ObjectNode input = fixture();
        insertFaq(UUID.fromString(faq(input, 0).path("id").asText()), "Different existing answer", true);
        jdbc.update("INSERT INTO public.products(sku,name) VALUES ('BE10-UNRELATED','Preserve on late failure')");
        JsonNode before = snapshot();
        SQLException error = rejected(input.toString(), "BE10_FAQ_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).contains("field=answer_template", "products_inserted_before_failure=3");
        assertThat(snapshot()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.products WHERE sku LIKE 'DEMO-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.faqs", Integer.class)).isEqualTo(1);
    }

    @Test
    void fixedProductUuidIsStableAndCannotCollideWithUnrelatedSku() throws Exception {
        ObjectNode input = fixture();
        UUID id = UUID.randomUUID();
        product(input, 0).put("id", id.toString());
        run(input);
        assertCounts(run(input), 0, 3, 0, 3);
        entityManager.clear();
        assertThat(products.findBySku("DEMO-HEADPHONE-01").orElseThrow().getId()).isEqualTo(id);
        JsonNode before = snapshot();
        ObjectNode other = input.deepCopy();
        product(other, 0).put("sku", "BE10-DIFFERENT-SKU");
        SQLException error = rejected(other.toString(), "BE10_PRODUCT_CONFLICT", "P0001", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).contains("field=id");
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sku_duplicate","product_id_duplicate","faq_id_duplicate","faq_pair_duplicate"})
    void sourceDuplicatesFailBeforeInsertingAnyRow(String kind) throws Exception {
        ObjectNode input = fixture();
        String category;
        switch (kind) {
            case "sku_duplicate" -> {
                product(input, 1).put("sku", product(input, 0).path("sku").asText());
                category = "BE10_DUPLICATE_SKU";
            }
            case "product_id_duplicate" -> {
                String id = UUID.randomUUID().toString();
                product(input, 0).put("id", id); product(input, 1).put("id", id);
                category = "BE10_DUPLICATE_ID";
            }
            case "faq_id_duplicate" -> {
                faq(input, 1).put("id", faq(input, 0).path("id").asText());
                category = "BE10_DUPLICATE_ID";
            }
            default -> {
                faq(input, 1).put("subtopic", faq(input, 0).path("subtopic").asText());
                category = "BE10_DUPLICATE_FAQ_PAIR";
            }
        }
        rejected(input.toString(), category, "22023", "ai_chatbot_test", "ai_chatbot_test_app");
        assertEmptySeedTables();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sku_missing","sku_blank","sku_long","name_blank","category_long","price_negative",
            "price_overflow","price_rounding","price_string","stock_negative","stock_fraction","stock_overflow",
            "json_string","active_string","product_uuid","faq_uuid","intent","subtopic","faq_content","unknown_field",
            "official_classification","missing_array","empty_array"})
    void invalidSourceValuesFailWithSpecificCategoryWithoutPartialInsert(String kind) throws Exception {
        ObjectNode input = fixture();
        String field;
        switch (kind) {
            case "sku_missing" -> { product(input, 0).remove("sku"); field = "product_fields"; }
            case "sku_blank" -> { product(input, 0).put("sku", " "); field = "sku"; }
            case "sku_long" -> { product(input, 0).put("sku", "s".repeat(81)); field = "sku"; }
            case "name_blank" -> { product(input, 0).put("name", " "); field = "name"; }
            case "category_long" -> { product(input, 0).put("category", "c".repeat(121)); field = "category"; }
            case "price_negative" -> { product(input, 0).put("price", -1); field = "price"; }
            case "price_overflow" -> { product(input, 0).put("price", new BigDecimal("10000000000")); field = "price"; }
            case "price_rounding" -> { product(input, 0).put("price", new BigDecimal("1.001")); field = "price"; }
            case "price_string" -> { product(input, 0).put("price", "249000"); field = "price"; }
            case "stock_negative" -> { product(input, 0).put("stock_qty", -1); field = "stock_qty"; }
            case "stock_fraction" -> { product(input, 0).put("stock_qty", new BigDecimal("1.5")); field = "stock_qty"; }
            case "stock_overflow" -> { product(input, 0).put("stock_qty", 2147483648L); field = "stock_qty"; }
            case "json_string" -> { product(input, 0).put("attributes_json", "{}"); field = "attributes_json"; }
            case "active_string" -> { product(input, 0).put("is_active", "true"); field = "is_active"; }
            case "product_uuid" -> { product(input, 0).put("id", "invalid"); field = "product_id"; }
            case "faq_uuid" -> { faq(input, 0).put("id", "invalid"); field = "faq_id"; }
            case "intent" -> { faq(input, 0).put("intent_code", "UNSUPPORTED"); field = "intent_code"; }
            case "subtopic" -> { faq(input, 0).put("subtopic", " "); field = "subtopic"; }
            case "faq_content" -> { faq(input, 2).put("answer_template", " "); field = "faq_content"; }
            case "unknown_field" -> { product(input, 0).put("updated_at", "unapproved"); field = "product_fields"; }
            case "official_classification" -> { input.put("classification", "OFFICIAL"); field = "manifest"; }
            case "missing_array" -> { input.remove("faqs"); field = "manifest"; }
            default -> { input.set("faqs", mapper.createArrayNode()); field = "empty_dataset"; }
        }
        rejected(input.toString(), "BE10_VALIDATION field=" + field, "22023", "ai_chatbot_test", "ai_chatbot_test_app");
        assertEmptySeedTables();
    }

    @Test
    void malformedJsonIsRejectedWithSanitizedDiagnostic() throws Exception {
        SQLException error = rejected("{not-json", "BE10_INVALID_JSON", "22023", "ai_chatbot_test", "ai_chatbot_test_app");
        assertThat(error.getMessage()).doesNotContain("{not-json");
        assertEmptySeedTables();
    }

    @Test
    void targetAndIdentityExpectationMismatchesAbortBeforeDmlOnAuthorizedTestConnection() throws Exception {
        rejected(fixture().toString(), "BE10_TARGET_MISMATCH", "P0001", "wrong_expected_database", "ai_chatbot_test_app");
        rejected(fixture().toString(), "BE10_IDENTITY_MISMATCH", "P0001", "ai_chatbot_test", "wrong_expected_role");
        assertEmptySeedTables();
    }

    @Test
    void actualPsqlInvocationVerifiesBothRunsThenRollsBackWithExitZero() throws Exception {
        ProcessResult result = psql(fixture().toString());
        assertThat(result.exit()).isZero();
        assertThat(result.output()).contains("BE10_VERIFICATION_ROLLED_BACK_NO_COMMITTED_SEED");
        List<JsonNode> rows = result.output().lines().filter(line -> line.startsWith("{"))
                .map(line -> {
                    try { return mapper.readTree(line); }
                    catch (Exception ex) { throw new IllegalStateException("Invalid psql result JSON", ex); }
                }).toList();
        assertThat(rows).hasSize(2);
        assertCounts(rows.get(0), 3, 0, 3, 0);
        assertCounts(rows.get(1), 0, 3, 0, 3);
        assertEmptySeedTables();
    }

    @Test
    void actualPsqlVerifiesBundledDatasetThenRollsBack() throws Exception {
        ProcessResult result = psql("verify-demo-seed.sql", null);
        assertThat(result.exit()).isZero();
        assertThat(result.output()).contains("BE10_VERIFICATION_ROLLED_BACK_NO_COMMITTED_SEED");
        List<String> rows = result.output().lines().filter(line -> line.startsWith("{")).toList();
        assertThat(rows).hasSize(2);
        assertDemoCounts(mapper.readTree(rows.get(0)), true);
        assertDemoCounts(mapper.readTree(rows.get(1)), false);
        assertEmptySeedTables();
    }

    @Test
    void developmentEntrypointRejectsActualTestDatabaseBeforeDml() throws Exception {
        ProcessResult result = psql("seed-demo.sql", null);
        assertThat(result.exit()).isEqualTo(3);
        assertThat(result.output()).contains("BE10_TARGET_MISMATCH").doesNotContain("BE10_DEMO_SEED_COMMITTED");
        assertEmptySeedTables();
    }

    @Test
    void actualPsqlPropagatesSqlFailureAsExitThreeAndLeavesNoRows() throws Exception {
        ProcessResult result = psql("{not-json");
        assertThat(result.exit()).isEqualTo(3);
        assertThat(result.output()).contains("BE10_INVALID_JSON")
                .doesNotContain("BE10_VERIFICATION_ROLLED_BACK_NO_COMMITTED_SEED", "{not-json");
        assertEmptySeedTables();
    }

    private ObjectNode fixture() throws Exception {
        return (ObjectNode) mapper.readTree(getClass().getResourceAsStream("/database/be10-demo-fixture.json"));
    }

    private ObjectNode demoDataset() throws Exception {
        jdbc.execute(Files.readString(Path.of("scripts/seed/electronics-retail-v2.1.0.sql"), StandardCharsets.UTF_8));
        return (ObjectNode) mapper.readTree(jdbc.queryForObject("SELECT current_setting('be10.dataset')", String.class));
    }

    private ObjectNode product(ObjectNode input, int index) {
        return (ObjectNode) input.path("products").get(index);
    }

    private ObjectNode faq(ObjectNode input, int index) {
        return (ObjectNode) input.path("faqs").get(index);
    }

    private void settings(String input, String expectedDatabase, String expectedRole) {
        jdbc.queryForObject("SELECT set_config('be10.dataset',?,true)", String.class, input);
        jdbc.queryForObject("SELECT set_config('be10.expected_database',?,true)", String.class, expectedDatabase);
        jdbc.queryForObject("SELECT set_config('be10.expected_role',?,true)", String.class, expectedRole);
        jdbc.queryForObject("SELECT set_config('be10.result','',true)", String.class);
    }

    private JsonNode run(ObjectNode input) throws Exception {
        settings(input.toString(), "ai_chatbot_test", "ai_chatbot_test_app");
        jdbc.execute(core);
        return mapper.readTree(jdbc.queryForObject("SELECT current_setting('be10.result')", String.class));
    }

    private SQLException rejected(String input, String category, String state, String expectedDatabase, String expectedRole) {
        settings(input, expectedDatabase, expectedRole);
        SQLException error = jdbc.execute((ConnectionCallback<SQLException>) connection -> {
            Savepoint savepoint = connection.setSavepoint();
            try (Statement statement = connection.createStatement()) {
                statement.execute(core);
                fail("Expected seed rejection: " + category);
                return null;
            } catch (SQLException ex) {
                connection.rollback(savepoint); // Recover the PG transaction; outer Spring transaction still rolls back.
                return ex;
            } finally {
                connection.releaseSavepoint(savepoint);
            }
        });
        assertThat((Throwable) error).isNotNull();
        assertThat(error.getSQLState()).isEqualTo(state);
        assertThat(error.getMessage()).contains(category);
        return error;
    }

    private JsonNode snapshot() throws Exception {
        return mapper.readTree(jdbc.queryForObject("""
                SELECT jsonb_build_object(
                  'products',coalesce((SELECT jsonb_agg(to_jsonb(p) ORDER BY sku) FROM public.products p),'[]'::jsonb),
                  'faqs',coalesce((SELECT jsonb_agg(to_jsonb(f) ORDER BY id) FROM public.faqs f),'[]'::jsonb))::text
                """, String.class));
    }

    private void assertPersisted(ObjectNode input) throws Exception {
        entityManager.clear();
        for (JsonNode source : input.path("products")) {
            Product row = products.findBySku(source.path("sku").asText()).orElseThrow();
            assertThat(row.getId()).isNotNull();
            assertThat(row.getName()).isEqualTo(source.path("name").asText());
            assertThat(row.getCategory()).isEqualTo(source.path("category").isNull() ? null : source.path("category").asText());
            if (source.path("price").isNull()) assertThat(row.getPrice()).isNull();
            else assertThat(row.getPrice()).isEqualByComparingTo(source.path("price").decimalValue());
            assertThat(row.getStockQty()).isEqualTo(source.path("stock_qty").isNull() ? null : source.path("stock_qty").intValue());
            assertThat(row.getAttributesJson()).isEqualTo(source.path("attributes_json"));
            assertThat(row.getActive()).isEqualTo(source.path("is_active").booleanValue());
            assertThat(row.getCreatedAt()).isNotNull();
            assertThat(row.getUpdatedAt()).isNotNull();
            if (row.getActive()) assertThat(products.findBySkuAndActiveTrue(row.getSku())).isPresent();
        }
        for (JsonNode source : input.path("faqs")) {
            Faq row = faqs.findById(UUID.fromString(source.path("id").asText())).orElseThrow();
            assertThat(row.getIntentCode()).isEqualTo(IntentCode.valueOf(source.path("intent_code").asText()));
            assertThat(row.getSubtopic()).isEqualTo(source.path("subtopic").asText());
            assertThat(row.getQuestion()).isEqualTo(source.path("question").asText());
            assertThat(row.getAnswerTemplate()).isEqualTo(source.path("answer_template").asText());
            assertThat(row.getActive()).isEqualTo(source.path("is_active").booleanValue());
            assertThat(row.getUpdatedAt()).isNotNull();
            if (row.getActive()) assertThat(faqs.findByIntentCodeAndSubtopicAndActiveTrue(row.getIntentCode(), row.getSubtopic()))
                    .get().extracting(Faq::getId).isEqualTo(row.getId());
        }
        assertThat(products.findBySku("BE10-NOT-FOUND")).isEmpty();
        assertThat(products.findBySkuAndActiveTrue("BE10-NOT-FOUND")).isEmpty();
        assertThat(faqs.findByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "BE10_NOT_FOUND")).isEmpty();
    }

    private void assertCounts(JsonNode result, int insertedProducts, int skippedProducts, int insertedFaqs, int skippedFaqs) {
        for (String field : List.of("products_inserted", "products_skipped", "faqs_inserted", "faqs_skipped",
                "expected_products", "expected_faqs", "verified_products", "verified_faqs")) {
            assertThat(result.has(field)).as("Required result field %s", field).isTrue();
            assertThat(result.get(field).isIntegralNumber()).as("Integer result field %s", field).isTrue();
        }
        assertThat(result.path("products_inserted").asInt()).isEqualTo(insertedProducts);
        assertThat(result.path("products_skipped").asInt()).isEqualTo(skippedProducts);
        assertThat(result.path("faqs_inserted").asInt()).isEqualTo(insertedFaqs);
        assertThat(result.path("faqs_skipped").asInt()).isEqualTo(skippedFaqs);
        assertThat(result.path("expected_products").asInt()).isEqualTo(3);
        assertThat(result.path("expected_faqs").asInt()).isEqualTo(3);
        assertThat(result.path("verified_products").asInt()).isEqualTo(3);
        assertThat(result.path("verified_faqs").asInt()).isEqualTo(3);
        assertThat(result.path("database").asText()).isEqualTo("ai_chatbot_test");
        assertThat(result.path("role").asText()).isEqualTo("ai_chatbot_test_app");
        assertThat(result.path("classification").asText()).isEqualTo("TEST_FIXTURE");
        assertThat(result.path("source_version").asText()).isEqualTo("be10-optional-sample-adapted-test-v1");
        assertThat(result.path("scope").asText()).isEqualTo("TRANSACTION_ONLY_NOT_COMMITTED");
    }

    private void assertDemoCounts(JsonNode result, boolean firstRun) {
        assertThat(result.path("products_inserted").asInt(-1)).isEqualTo(firstRun ? 28 : 0);
        assertThat(result.path("products_skipped").asInt(-1)).isEqualTo(firstRun ? 0 : 28);
        assertThat(result.path("faqs_inserted").asInt(-1)).isEqualTo(firstRun ? 36 : 0);
        assertThat(result.path("faqs_skipped").asInt(-1)).isEqualTo(firstRun ? 0 : 36);
        assertThat(result.path("verified_products").asInt(-1)).isEqualTo(28);
        assertThat(result.path("verified_faqs").asInt(-1)).isEqualTo(36);
        assertThat(result.path("classification").asText()).isEqualTo("DEMO_DATASET");
        assertThat(result.path("source_version").asText()).isEqualTo("electronics-retail-v2.1.0");
        assertThat(result.path("scope").asText()).isEqualTo("TRANSACTION_ONLY_NOT_COMMITTED");
    }

    private void insertFaq(UUID id, String answer, boolean active) {
        jdbc.update("INSERT INTO public.faqs(id,intent_code,subtopic,question,answer_template,is_active)"
                + " VALUES (?,'SHIPPING_POLICY','SHIPPING_FEE','Phí giao hàng bao nhiêu?',?,?)", id, answer, active);
    }

    private void assertEmptySeedTables() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.products", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.faqs", Integer.class)).isZero();
    }

    private ProcessResult psql(String input) throws Exception {
        return psql("verify-demo-seed.sql", input);
    }

    private ProcessResult psql(String entrypoint, String input) throws Exception {
        Path executable = Path.of("C:/Program Files/PostgreSQL/17/bin/psql.exe");
        assertThat(executable).exists();
        Path output = Files.createTempFile(Path.of("target"), "be10-psql-", ".log");
        List<String> command = new ArrayList<>(List.of(executable.toString(), "-X", "-w", "-A", "-t",
                "-v", "ON_ERROR_STOP=1", "-f", "scripts/seed/" + entrypoint));
        if (input == null) {
            command.addAll(List.of("-v", "be10_official=1"));
        }
        ProcessBuilder builder = new ProcessBuilder(command);
        Map<String, String> env = builder.environment();
        env.keySet().removeIf(key -> key.startsWith("PG") || key.startsWith("FLYWAY") || key.equals("DB_PASSWORD"));
        env.put("PGHOST", "127.0.0.1"); env.put("PGPORT", "5432");
        env.put("PGDATABASE", "ai_chatbot_test"); env.put("PGUSER", "ai_chatbot_test_app");
        env.put("PGPASSWORD", environment.getRequiredProperty("DB_PASSWORD"));
        env.put("PGCONNECT_TIMEOUT", "5"); env.put("PGCLIENTENCODING", "UTF8");
        env.remove("BE10_SEED_DATASET_BASE64");
        if (input != null) {
            env.put("BE10_SEED_DATASET_BASE64", Base64.getEncoder().encodeToString(input.getBytes(StandardCharsets.UTF_8)));
        }
        Process process = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            fail("psql fixture verification timed out");
        }
        return new ProcessResult(process.exitValue(), Files.readString(output, StandardCharsets.UTF_8));
    }

    private record ProcessResult(int exit, String output) { }
}
