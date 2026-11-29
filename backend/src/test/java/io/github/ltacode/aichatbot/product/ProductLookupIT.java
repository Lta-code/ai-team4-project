package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.ml.MlAnalysis.Entity;
import io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Match;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Category;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome.*;
import static io.github.ltacode.aichatbot.product.ProductLookupServiceTest.EMPTY_ATTRIBUTES;
import static io.github.ltacode.aichatbot.product.ProductLookupServiceTest.simple;
import static io.github.ltacode.aichatbot.product.ProductLookupServiceTest.slots;
import static io.github.ltacode.aichatbot.product.ProductLookupServiceTest.synthetic;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=validate", "chatbot.ai-processing.enabled=false"
})
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProductLookupIT {
    private static final String DATABASE = "ai_chatbot_be22_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DATABASE;
    private static final String APP = DATABASE + "_app";
    private static final String FIXTURE = DATABASE + "_fixture";
    private static final String INSERT = """
            INSERT INTO public.products(sku,name,category,price,stock_qty,attributes_json,is_active)
            VALUES (?,?,?,?,?,CAST(? AS jsonb),?)
            """;
    private static final String IDENTITY = """
            SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                   host(inet_server_addr()) || ':' || inet_server_port()
            """;
    private static final String LITERAL_NAME = "O'Brien %_!\\ \"' OR 1=1 -- synthetic";
    private static final String MOUSE = "RT-PK-001";
    private static final String BASE_PHONE = "RT-DT-001";
    private static final String PRO_PHONE = "RT-DT-002";

    @Autowired private DataSource runtimeSource;
    @Autowired private ProductLookupService service;
    private DriverManagerDataSource fixtureSource;
    private JdbcTemplate runtime;
    private String baseline;

    @DynamicPropertySource
    static void guardTarget(DynamicPropertyRegistry registry) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE22_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use the approved BE-22 disposable database and roles");
        }
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
        registry.add("spring.datasource.password", () -> System.getenv("DB_PASSWORD"));
    }

    @BeforeAll
    void guardedSyntheticFixture() {
        runtime = new JdbcTemplate(runtimeSource);
        fixtureSource = new DriverManagerDataSource(URL, FIXTURE,
                Objects.requireNonNull(System.getenv("BE22_FIXTURE_PASSWORD"), "Fixture credential required"));
        var fixture = new JdbcTemplate(fixtureSource);
        checkIdentity(runtime, APP);
        checkIdentity(fixture, FIXTURE);
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.products", Integer.class)).isZero();

        List<Object[]> rows = new ArrayList<>();
        rows.add(row(MOUSE, "Synthetic Budget Mouse", "phu_kien", "249999.00", null,
                """
                {"accessory_type":"Chuột","connection":"Bluetooth","source":{"fixture":true}}
                """, true));
        rows.add(row("RT-PK-002", "Synthetic Inactive Mouse", "phu_kien", "100000.00", 9,
                """
                {"accessory_type":"Chuột","connection":"Bluetooth"}
                """, false));
        rows.add(row("RT-PK-003", "Synthetic Budget Keyboard", "phu_kien", "179999.00", 1,
                """
                {"accessory_type":"Bàn phím","connection":"USB có dây"}
                """, true));
        rows.add(row(BASE_PHONE, "Example Phone 17", "dien_thoai", "250.00", null, "{}", true));
        rows.add(row(PRO_PHONE, "Example Phone 17 Pro", "dien_thoai", "100.00", 1, "{}", true));
        rows.add(row("RT-DT-003", "Archived Phone 17 Lite", "dien_thoai", "50.00", 2, "{}", false));
        rows.add(row("RT-DT-004", "Ambiguous Model", "dien_thoai", null, 0, "{}", true));
        rows.add(row("RT-DT-005", "AMBIGUOUS MODEL", "dien_thoai", null, null, "{}", true));
        rows.add(row("RT-DT-006", "Ambiguous Model", "dien_thoai", "1.00", null, "{}", false));
        rows.add(row("RT-DT-007", Normalizer.normalize("Studio\u00a0  ĐIỆN THOẠI X+", Normalizer.Form.NFD),
                "dien_thoai", null, null, "{}", true));
        rows.add(row("RT-DT-008", LITERAL_NAME, "dien_thoai", null, null, "{}", true));
        rows.add(row("RT-DT-009", "Wildcard decoy AB!", "dien_thoai", null, null, "{}", true));
        rows.add(row("RT-DT-090", "Zero Price", "dien_thoai", "0.00", null, "{}", true));
        rows.add(row("RT-DT-091", "Maximum Price", "dien_thoai", "9999999999.99", null, "{}", true));
        rows.add(row("RT-MH-001", "Price Below", "man_hinh", "299999.99", null, "{}", true));
        rows.add(row("RT-MH-002", "Price Boundary", "man_hinh", "300000.00", 0, "{}", true));
        rows.add(row("RT-MH-003", "Price Above", "man_hinh", "300000.01", 12, "{}", true));
        rows.add(row("RT-MH-004", "Price Unknown", "man_hinh", null, null, "{}", true));
        rows.add(row("RT-MH-005", "Price Inactive", "man_hinh", "100000.00", 1, "{}", false));
        rows.add(row("RT-LT-001", "Numeric RAM", "laptop", "2000000.00", null,
                """
                {"ram_gb":8,"storage_gb":256}
                """, true));
        rows.add(row("RT-LT-002", "Equivalent JSON Number", "laptop", "2200000.00", null,
                """
                {"ram_gb":8.0,"storage_gb":256}
                """, true));
        rows.add(row("RT-LT-003", "JSON String RAM", "laptop", "1000000.00", null,
                """
                {"ram_gb":"8","storage_gb":256,"connection":{"name":"Bluetooth"}}
                """, true));
        rows.add(row("RT-LT-004", "Missing RAM", "laptop", "1000000.00", null,
                """
                {"storage_gb":256}
                """, true));
        rows.add(row("RT-LT-005", "JSON Null RAM", "laptop", "1000000.00", null,
                """
                {"ram_gb":null,"storage_gb":256}
                """, true));
        rows.add(row("RT-LT-006", "JSON Array RAM", "laptop", "1000000.00", null,
                """
                {"ram_gb":[8],"storage_gb":256}
                """, true));
        rows.add(row("RT-LT-007", "Malformed Capacity", "laptop", "1000000.00", null,
                """
                {"ram_gb":8.1,"storage_gb":2147483648}
                """, true));
        rows.add(row("RT-LT-008", "Inactive Numeric RAM", "laptop", "1000000.00", null,
                """
                {"ram_gb":8,"storage_gb":256}
                """, false));
        rows.add(row("RT-LT-009", "Wrong Storage Type", "laptop", "1000000.00", null,
                """
                {"ram_gb":8,"storage_gb":"256"}
                """, true));
        for (int i = 21; i >= 1; i--) {
            rows.add(row(String.format(Locale.ROOT, "RT-TB-%03d", i), "Limited Tablet Model", "may_tinh_bang",
                    null, null, "{}", true));
            if (i <= 20) {
                rows.add(row(String.format(Locale.ROOT, "RT-PC-%03d", i), "Synthetic Desktop " + i, "may_tinh_de_ban",
                        null, null, "{}", true));
            }
        }
        fixture.batchUpdate(INSERT, rows);
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.products", Integer.class)).isEqualTo(rows.size());
        baseline = fingerprint();
        System.out.println("BE22 FIXTURES PASS | isolated PostgreSQL runtime and INSERT-only fixtures | " + rows.size() + " synthetic products");
    }

    @AfterAll
    void factsWereReadWithoutChangingSyntheticCatalog() {
        if (baseline != null) {
            assertThat(fingerprint()).isEqualTo(baseline);
            System.out.println("BE22 DATA POSTFLIGHT PASS | disposable product fingerprint unchanged by lookup");
        }
    }

    @Test
    void headphoneIsBlockedEvenWithRealMatchingBluetoothMouseAndSupportedQueryWorks() {
        var analyzer = new SlotExtractor();
        var controllerText = "chuột Bluetooth dưới 300k";
        var supported = service.lookup(Intent.PRODUCT_RECOMMENDATION,
                analyzer.extract(controllerText, synthetic(Intent.PRODUCT_RECOMMENDATION)));
        assertThat(supported.outcome()).isEqualTo(RECOMMENDATION_RESULTS);
        assertSkus(supported, MOUSE);
        assertThat(supported.products().getFirst().attributes().connection()).isEqualTo("Bluetooth");
        assertThat(supported.products().getFirst().stockQty()).isNull();
        var unsupported = service.lookup(Intent.PRODUCT_RECOMMENDATION, analyzer.extract("tai nghe Bluetooth dưới 300k",
                synthetic(Intent.PRODUCT_RECOMMENDATION, new Entity(EntityType.PRODUCT, "tai nghe"))));
        assertThat(unsupported.outcome()).isEqualTo(UNSUPPORTED_CRITERIA);
        assertThat(unsupported.issues()).containsExactly(Issue.UNKNOWN_CATEGORY);
        assertThat(unsupported.unresolved()).containsExactly(new RequestedCriterion(Criterion.CATEGORY, "tai nghe"));
        assertThat(unsupported.products()).isEmpty();
        assertThat(unsupported.references()).isEmpty();
        System.out.println("BE22 HEADPHONE PASS | UNKNOWN_CATEGORY retained | active Bluetooth mouse under 300000 exists | no headphone match");
        System.out.println("BE22 SUPPORTED LOOKUP PASS | BE-21 chuột/Bluetooth/LT -> active fixture product in PostgreSQL");
    }

    @Test
    void activeSkuAndExactNameResolveAndArchivedSkuOrNameDoNot() {
        assertSkus(sku(BASE_PHONE), BASE_PHONE);
        assertThat(sku(BASE_PHONE).references().getFirst().match()).isEqualTo(Match.EXACT_MATCH);
        assertThat(sku("RT-DT-003").outcome()).isEqualTo(NOT_FOUND);
        assertThat(sku("RT-DT-099").outcome()).isEqualTo(NOT_FOUND);
        assertThat(name("archived phone 17 lite").outcome()).isEqualTo(NOT_FOUND);
        assertThat(name("archived phone").outcome()).isEqualTo(NOT_FOUND);
        assertThat(name("example phone 17").outcome()).isEqualTo(RESOLVED);
        assertSkus(name("example phone 17"), BASE_PHONE);
        assertSkus(name("example phone 17 pro"), PRO_PHONE);
    }

    @Test
    void exactNamePrecedesLiteralCandidatesAndIsNotReplacedWhenItsPriceConflicts() {
        var partial = name("phone 17 pro");
        assertThat(partial.outcome()).isEqualTo(CANDIDATE_MATCH);
        assertThat(partial.references().getFirst().match()).isEqualTo(Match.CANDIDATE_MATCH);
        assertSkus(partial, PRO_PHONE);

        var many = name("example phone");
        assertThat(many.outcome()).isEqualTo(AMBIGUOUS_IDENTITY);
        assertThat(many.references().getFirst().match()).isEqualTo(Match.CANDIDATE_MATCH);
        assertSkus(many, BASE_PHONE, PRO_PHONE);

        var exact = name("ambiguous model");
        assertThat(exact.outcome()).isEqualTo(AMBIGUOUS_IDENTITY);
        assertThat(exact.references().getFirst().match()).isEqualTo(Match.EXACT_MATCH);
        assertSkus(exact, "RT-DT-004", "RT-DT-005");

        var conflicts = service.lookup(Intent.PRODUCT_INFO, slots(List.of("Example Phone 17"), List.of(), List.of(),
                EMPTY_ATTRIBUTES, List.of(price(Comparison.LT, "150")), List.of(), List.of()));
        assertThat(conflicts.outcome()).isEqualTo(NOT_FOUND);
        assertThat(conflicts.products()).isEmpty();
        System.out.println("BE22 IDENTITY PASS | active exact SKU/name | active exact precedes literal candidate | ambiguous matches retained");
    }

    @Test
    void unicodeNormalizationPreservesAccentsAndLiteralWildcardAndSqlShapedData() {
        assertThat(name("studio điện thoại x+").outcome()).isEqualTo(RESOLVED);
        assertSkus(name("  STUDIO Điện   thoại X+  "), "RT-DT-007");
        assertThat(name("studio dien thoai x+").outcome()).isEqualTo(NOT_FOUND);
        assertThat(name(LITERAL_NAME).outcome()).isEqualTo(RESOLVED);
        assertSkus(name(LITERAL_NAME), "RT-DT-008");
        assertThat(name("%_!\\").outcome()).isEqualTo(CANDIDATE_MATCH);
        assertSkus(name("%_!\\"), "RT-DT-008");
        assertThat(name("missing' OR 1=1 --").outcome()).isEqualTo(NOT_FOUND);
        System.out.println("BE22 LITERALS PASS | Unicode and punctuation preserved | LIKE escapes and bind parameters");
    }

    @Test
    void multipleReferencesRetainPerReferenceStatusAndDoNotSubstituteForAnUnknownSku() {
        var agree = service.lookup(Intent.PRODUCT_INFO, simple(List.of("Example Phone 17"), List.of(BASE_PHONE)));
        assertThat(agree.outcome()).isEqualTo(RESOLVED);
        assertSkus(agree, BASE_PHONE);
        assertThat(agree.references()).allMatch(ProductLookupResult.ReferenceResult::exactIdentity);
        var conflict = service.lookup(Intent.PRODUCT_INFO, simple(List.of("Example Phone 17 Pro"), List.of(BASE_PHONE)));
        assertThat(conflict.outcome()).isEqualTo(CONFLICTING_REFERENCES);
        assertThat(conflict.products()).isEmpty();
        assertThat(conflict.references()).extracting(ref -> ref.candidates().getFirst().sku())
                .containsExactly(BASE_PHONE, PRO_PHONE);
        var missingSku = service.lookup(Intent.PRODUCT_INFO, simple(List.of("Example Phone 17 Pro"), List.of("RT-DT-099")));
        assertThat(missingSku.outcome()).isEqualTo(NOT_FOUND);
        assertThat(missingSku.references()).extracting(ProductLookupResult.ReferenceResult::match)
                .containsExactly(Match.NOT_FOUND, Match.NOT_EVALUATED);

        var full = service.lookup(Intent.PRODUCT_COMPARISON,
                simple(List.of("Example Phone 17", "Example Phone 17 Pro"), List.of()));
        assertThat(full.outcome()).isEqualTo(RESOLVED);
        assertSkus(full, BASE_PHONE, PRO_PHONE);
        var partial = service.lookup(Intent.PRODUCT_COMPARISON,
                simple(List.of("Example Phone 17", "Unknown Product"), List.of()));
        assertThat(partial.outcome()).isEqualTo(PARTIAL_COMPARISON);
        assertThat(partial.products()).isEmpty();
        assertThat(partial.references()).extracting(ProductLookupResult.ReferenceResult::match)
                .containsExactly(Match.EXACT_MATCH, Match.NOT_FOUND);
        var duplicate = service.lookup(Intent.PRODUCT_COMPARISON,
                simple(List.of("Example Phone 17"), List.of(BASE_PHONE)));
        assertThat(duplicate.outcome()).isEqualTo(DUPLICATE_PRODUCT);
        var sameId = duplicate.references().getFirst().candidates().getFirst().id();
        assertThat(duplicate.references()).extracting(ref -> ref.candidates().getFirst().id())
                .containsExactly(sameId, sameId);
        System.out.println("BE22 REFERENCES PASS | agreeing/conflicting SKU-name | unknown SKU never falls back | comparison partial and same row detected");
    }

    @ParameterizedTest
    @CsvSource({"LT,RT-MH-001", "LTE,RT-MH-001 RT-MH-002", "GT,RT-MH-003", "GTE,RT-MH-002 RT-MH-003"})
    void matchesExactPostgreSqlPriceBoundary(Comparison comparison, String expected) {
        var result = filtered(Category.MONITOR, List.of(price(comparison, "300000.00")));
        assertThat(result.outcome()).isEqualTo(RECOMMENDATION_RESULTS);
        assertSkus(result, expected.split(" "));
    }

    @Test
    void inclusivePriceRangeAndKnownZeroMaxAndNullFacts() {
        var range = filtered(Category.MONITOR, List.of(price(Comparison.GTE, "299999.99"), price(Comparison.LTE, "300000.01")));
        assertSkus(range, "RT-MH-001", "RT-MH-002", "RT-MH-003");
        assertThat(range.products()).extracting(ProductFacts::stockQty).containsExactly(null, 0, 12);
        assertThat(range.products()).extracting(ProductFacts::price).containsExactly(
                new BigDecimal("299999.99"), new BigDecimal("300000.00"), new BigDecimal("300000.01"));
        var unknown = sku("RT-MH-004").products().getFirst();
        assertThat(unknown.price()).isNull();
        assertThat(unknown.stockQty()).isNull();
        assertThat(sku("RT-DT-090").products().getFirst().price()).isEqualTo(new BigDecimal("0.00"));
        assertThat(sku("RT-DT-091").products().getFirst().price()).isEqualTo(new BigDecimal("9999999999.99"));
        assertThat(filtered(Category.MONITOR, List.of(price(Comparison.GT, "0.01"), price(Comparison.LT, "0.02"))).outcome())
                .isEqualTo(INVALID_CRITERIA);
        System.out.println("BE22 PRICE AND NULL PASS | 299999.99 / 300000.00 / 300000.01 | NULL distinct from zero for facts");
    }

    @Test
    void typedJsonbAndCombinedConstraintsRejectMissingNullWrongTypeAndInactiveRows() {
        var extractor = new SlotExtractor();
        var combined = extractor.extract("laptop RAM 8GB và lưu trữ 256GB dưới 2,1 triệu",
                synthetic(Intent.PRODUCT_RECOMMENDATION));
        var result = service.lookup(Intent.PRODUCT_RECOMMENDATION, combined);
        assertThat(result.outcome()).isEqualTo(RECOMMENDATION_RESULTS);
        assertSkus(result, "RT-LT-001");
        assertThat(result.products().getFirst().attributes()).isEqualTo(new ProductFacts.Attributes(null, null, 8, 256));
        var noPrice = extractor.extract("laptop RAM 8GB và lưu trữ 256GB", synthetic(Intent.PRODUCT_RECOMMENDATION));
        assertSkus(service.lookup(Intent.PRODUCT_RECOMMENDATION, noPrice), "RT-LT-001", "RT-LT-002");
        for (String sku : List.of("RT-LT-003", "RT-LT-004", "RT-LT-005", "RT-LT-006", "RT-LT-007")) {
            assertThat(sku(sku).products().getFirst().attributes().ramGb()).isNull();
        }
        assertThat(sku("RT-LT-003").products().getFirst().attributes().connection()).isNull();
        assertThat(sku("RT-LT-007").products().getFirst().attributes().storageGb()).isNull();
        assertThat(sku("RT-LT-009").products().getFirst().attributes().storageGb()).isNull();
        assertThat(service.lookup(Intent.PRODUCT_INFO, slots(List.of(), List.of(MOUSE), List.of(Category.LAPTOP),
                EMPTY_ATTRIBUTES, List.of(), List.of(), List.of())).outcome()).isEqualTo(NOT_FOUND);
        System.out.println("BE22 JSONB PASS | typed numeric/string equality | missing, JSON null and malformed values excluded | AND filters");
    }

    @Test
    void boundedResultsDistinguishExactLimitFromTruncationAndRemainStable() {
        var exact = filtered(Category.DESKTOP, List.of());
        assertThat(exact.outcome()).isEqualTo(RECOMMENDATION_RESULTS);
        assertThat(exact.products()).hasSize(20);
        assertThat(exact.truncated()).isFalse();
        var over = filtered(Category.TABLET, List.of());
        assertThat(over.outcome()).isEqualTo(RECOMMENDATION_RESULTS);
        assertThat(over.products()).hasSize(20);
        assertThat(over.truncated()).isTrue();
        assertThat(over.products().getFirst().sku()).isEqualTo("RT-TB-001");
        assertThat(over.products().getLast().sku()).isEqualTo("RT-TB-020");
        assertThat(filtered(Category.TABLET, List.of()).products()).containsExactlyElementsOf(over.products());
        var identity = name("limited tablet model");
        assertThat(identity.outcome()).isEqualTo(AMBIGUOUS_IDENTITY);
        assertThat(identity.truncated()).isTrue();
        assertThat(identity.references().getFirst().exactIdentity()).isFalse();
        System.out.println("BE22 LIMIT PASS | exact 20 not truncated | 21 yields 20 in stable SKU order | no unique identity");
    }

    @Test
    void postgresPermissionErrorsRemainDistinguishableFromMissingRowsAndRuntimeCannotWrite() throws SQLException {
        var wrongRole = new ProductLookupService(new ProductCatalogQuery(JdbcClient.create(fixtureSource)),
                new JdbcTransactionManager(fixtureSource));
        var failed = wrongRole.lookup(Intent.PRODUCT_INFO, simple(List.of(), List.of(MOUSE)));
        assertThat(failed.outcome()).isEqualTo(DATABASE_FAILURE);
        assertThat(failed.toString()).doesNotContain("permission denied", "SELECT", FIXTURE, MOUSE);
        assertThat(sku("RT-PK-999").outcome()).isEqualTo(NOT_FOUND);

        try (var app = runtimeSource.getConnection()) {
            app.setAutoCommit(false);
            try (var statement = app.prepareStatement(INSERT)) {
                Object[] denied = row("RT-PK-998", "Unauthorized Write Probe", "phu_kien", null, null, "{}", true);
                for (int i = 0; i < denied.length; i++) {
                    statement.setObject(i + 1, denied[i]);
                }
                assertThatThrownBy(statement::executeUpdate).isInstanceOfSatisfying(SQLException.class,
                        error -> assertThat(error.getSQLState()).isEqualTo("42501"));
            } finally {
                app.rollback();
            }
        }
        System.out.println("BE22 PERMISSION PASS | runtime INSERT rejected by PostgreSQL | unauthorized SELECT maps to DATABASE_FAILURE");
    }

    private ProductLookupResult sku(String sku) {
        return service.lookup(Intent.PRODUCT_INFO, simple(List.of(), List.of(sku)));
    }

    private ProductLookupResult name(String name) {
        return service.lookup(Intent.PRODUCT_INFO, simple(List.of(name), List.of()));
    }

    private ProductLookupResult filtered(Category category, List<Price> prices) {
        return service.lookup(Intent.PRODUCT_RECOMMENDATION,
                slots(List.of(), List.of(), List.of(category), EMPTY_ATTRIBUTES, prices, List.of(), List.of()));
    }

    private String fingerprint() {
        return runtime.queryForObject("""
                SELECT md5(string_agg(jsonb_build_array(id, sku, name, category, price, stock_qty,
                    attributes_json, is_active)::text, '\n' ORDER BY sku)) FROM public.products
                """, String.class);
    }

    private static void checkIdentity(JdbcTemplate jdbc, String role) {
        assertThat(jdbc.queryForObject(IDENTITY, String.class)).isEqualTo(DATABASE + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private static void assertSkus(ProductLookupResult result, String... expected) {
        assertThat(result.products()).extracting(ProductFacts::sku).containsExactly(expected);
    }

    private static Price price(Comparison comparison, String amount) {
        return new Price(comparison, new BigDecimal(amount));
    }

    private static Object[] row(String sku, String name, String category, String price, Integer stock, String attrs,
                                boolean active) {
        return new Object[]{sku, name, category, price == null ? null : new BigDecimal(price), stock, attrs, active};
    }
}
