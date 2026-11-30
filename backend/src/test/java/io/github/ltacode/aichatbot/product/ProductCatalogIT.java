package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static io.github.ltacode.aichatbot.product.ProductCatalogController.PATH;
import static io.github.ltacode.aichatbot.product.ProductLookupServiceTest.simple;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H"
})
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProductCatalogIT {
    private static final String DB = "ai_chatbot_be32_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String INSERT = """
            INSERT INTO public.products(sku,name,category,price,stock_qty,attributes_json,is_active)
            VALUES (?,?,?,?,?,CAST(? AS jsonb),?)
            """;
    private static final String BASE = "RT-DT-001";
    private static final String PRO = "RT-DT-002";
    private static final String UNKNOWN = "RT-DT-003";
    private static final String DECOY = "RT-DT-004";
    private static final String ZERO = "RT-PK-001";
    private static final String MAX = "RT-LT-001";
    private static final String LITERAL = "O'Brien %_!\\ +";

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private ProductLookupService lookup;
    @Autowired private GuestTokenService guestTokens;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private List<String> baseline;

    @DynamicPropertySource
    static void guardTarget(DynamicPropertyRegistry registry) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE32_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use the approved BE-32 disposable database and roles");
        }
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
    }

    @BeforeAll
    void seedWithInsertOnlyRole() {
        var fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE,
                Objects.requireNonNull(System.getenv("BE32_FIXTURE_PASSWORD"), "Fixture credential required")));
        assertIdentity(runtime, APP);
        assertIdentity(fixture, FIXTURE);
        assertThat(runtime.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0
                FROM pg_constraint WHERE conname='ck_intent_predictions_intent'
                  AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
        assertThat(snapshot()).isEmpty();
        assertThat(fixture.update(INSERT, ZERO, LITERAL, null, new BigDecimal("0.00"), 0, "{}", true)).isOne();
        String proName = Normalizer.normalize("  ĐIỆN\u00a0\u2003 THOẠI Demo+ Pro  ", Normalizer.Form.NFD);
        assertThat(fixture.update(INSERT + ", (?,?,?,?,?,CAST(? AS jsonb),?), (?,?,?,?,?,CAST(? AS jsonb),?)",
                BASE, "Điện thoại Demo+", "dien_thoai", new BigDecimal("250.00"), null, """
                {"accessory_type":"phụ kiện","connection":"USB","ram_gb":8.0,"storage_gb":128,
                 "source":{"fixture":true},"brand":"private fixture"}
                """, true,
                PRO, proName, "dien_thoai", new BigDecimal("300.00"), 5, """
                {"accessory_type":7,"connection":{},"ram_gb":8.5,"storage_gb":2147483648,"source":true}
                """, true,
                UNKNOWN, "Điện thoại Demo+ Chưa có giá", "dien_thoai", null, null, "{}", true)).isEqualTo(3);
        assertThat(fixture.update(INSERT, DECOY, "Dien thoai Demo+", "dien_thoai", new BigDecimal("250.00"),
                5, "{}", true)).isOne();
        assertThat(fixture.update(INSERT, MAX, "Synthetic maximum price", "laptop", new BigDecimal("9999999999.99"),
                1, "{}", true)).isOne();
        assertThat(fixture.update(INSERT, "RT-DT-005", "Điện thoại Demo+ Inactive", "dien_thoai", new BigDecimal("250.00"),
                3, "{}", false)).isOne();
        assertThat(fixture.update(INSERT, "RT-PK-002", "O'Brien XY!\\ +", "phu_kien", new BigDecimal("0.01"),
                null, "{\"ram_gb\":\"16\",\"storage_gb\":0}", true)).isOne();
        baseline = snapshot();
        assertThat(baseline).hasSize(8);
    }

    @AfterAll
    void noCatalogWrites() {
        if (baseline != null) {
            assertThat(snapshot()).isEqualTo(baseline);
            System.out.println("BE32 SNAPSHOT PASS | independent SELECT observed all 8 fixture rows unchanged");
        }
    }

    @Test
    void publicProjectionAndAuthorizationHeaders() throws Exception {
        JsonNode expected = page(get(PATH), 0, 50, false);
        assertThat(expected).hasSize(7);
        var base = product(expected, BASE);
        var id = runtime.queryForObject("SELECT id::text FROM public.products WHERE sku=?", String.class, BASE);
        assertThat(base).isEqualTo(json.readTree("""
                {"id":"%s","sku":"RT-DT-001","name":"Điện thoại Demo+","category":"dien_thoai", "price":"250.00",
                 "stockQty":null,"attributes":{"accessory_type":"phụ kiện","connection":"USB","ram_gb":8,"storage_gb":128}}
                """.formatted(id)));
        assertThat(product(expected, PRO).path("attributes")).isEqualTo(json.createObjectNode());
        assertThat(product(expected, "RT-PK-002").path("attributes")).isEqualTo(json.createObjectNode());
        assertThat(product(expected, UNKNOWN).path("price").isNull()).isTrue();
        assertThat(product(expected, ZERO).path("category").isNull()).isTrue();
        assertThat(product(expected, ZERO).path("price").asText()).isEqualTo("0.00");
        assertThat(product(expected, ZERO).path("stockQty").intValue()).isZero();

        // Issuance produces a valid header format without requiring session-table grants on this target.
        String guest = "Guest " + guestTokens.issue().rawToken();
        for (String header : List.of(guest, "Bearer invalid", "Guest invalid")) {
            assertThat(page(get(PATH, header), 0, 50, false)).isEqualTo(expected);
        }
        for (String path : List.of("/api/v1/admin/products", "/api/v1/staff/queue")) {
            error(get(path), 401, "UNAUTHENTICATED");
            error(get(path, guest), 401, "UNAUTHENTICATED");
        }
        System.out.println("BE32 ACCESS PASS | real HTTP | active only, exact public DTO, headers independent, Admin/Staff protected");
    }

    @Test
    void unicodeAndLiteralSearchCombineWithExactFiltersAndInclusivePrices() throws Exception {
        String search = "\u00a0đIỆN\u2009\u2009THOẠI demo+\u0085";
        assertThat(skus(page(get(PATH + "?q=" + encode(search)), 0, 50, false)))
                .containsExactlyInAnyOrder(BASE, PRO, UNKNOWN);
        String nfdSearch = Normalizer.normalize(search, Normalizer.Form.NFD);
        assertThat(skus(page(get(PATH + "?q=" + encode(nfdSearch) + "&category=" + encode("\u3000dien_thoai\u0085")
                + "&minPrice=250.00&maxPrice=300.00"), 0, 50, false))).containsExactlyInAnyOrder(BASE, PRO);
        assertThat(skus(page(get(PATH + "?q=dt-00"), 0, 50, false)))
                .containsExactlyInAnyOrder(BASE, PRO, UNKNOWN, DECOY);
        assertThat(skus(page(get(PATH + "?q=" + encode(LITERAL)), 0, 50, false))).containsExactly(ZERO);
        assertThat(page(get(PATH + "?q=" + encode("' OR 1=1 --")), 0, 50, false)).isEmpty();
        assertThat(skus(page(get(PATH + "?maxPrice=0.00"), 0, 50, false))).containsExactly(ZERO);
        assertThat(skus(page(get(PATH + "?minPrice=9999999999.99"), 0, 50, false))).containsExactly(MAX);
        assertThat(skus(page(get(PATH + "?category=laptop"), 0, 50, false))).containsExactly(MAX);
        System.out.println("BE32 FILTER PASS | NFC/NFD input and rows, literal characters, SKU, category, inclusive price and NULL");
    }

    @Test
    void paginationUsesCreationAndUuidAndInvalidInputIsRejected() throws Exception {
        var expected = runtime.queryForList("SELECT sku FROM public.products WHERE is_active IS TRUE ORDER BY created_at,id",
                String.class);
        assertThat(expected.getFirst()).isEqualTo(ZERO);
        assertThat(runtime.queryForObject("""
                SELECT count(DISTINCT created_at) FROM public.products WHERE sku IN ('RT-DT-001','RT-DT-002','RT-DT-003')
                """, Integer.class)).isOne();
        var traversed = new ArrayList<String>();
        for (int page = 0; page < 4; page++) {
            traversed.addAll(skus(page(get(PATH + "?pageSize=2&page=" + page), page, 2, page < 3)));
        }
        assertThat(traversed).containsExactlyElementsOf(expected).doesNotHaveDuplicates();
        assertThat(page(get(PATH + "?page=999&pageSize=100"), 999, 100, false)).isEmpty();
        error(get(PATH + "?page=1&page=1"), 400, "VALIDATION_ERROR");
        error(get(PATH + "?isActive=false"), 400, "VALIDATION_ERROR");
        System.out.println("BE32 PAGINATION PASS | creation + UUID ties, no duplicate pages, actual overrun and invalid parameters");
    }

    @Test
    void be22UsesExactSkuAndExactNamePriority() {
        var bySku = lookup.lookup(Intent.PRODUCT_INFO, simple(List.of(), List.of(BASE)));
        assertThat(bySku.outcome()).isEqualTo(Outcome.RESOLVED);
        assertThat(bySku.products()).extracting(ProductFacts::sku).containsExactly(BASE);
        assertThat(bySku.products().getFirst().price()).isEqualByComparingTo("250.00");
        assertThat(bySku.products().getFirst().stockQty()).isNull();
        var byName = lookup.lookup(Intent.PRODUCT_INFO, simple(List.of("ĐIỆN THOẠI DEMO+"), List.of()));
        assertThat(byName.outcome()).isEqualTo(Outcome.RESOLVED);
        assertThat(byName.products()).extracting(ProductFacts::sku).containsExactly(BASE);
        assertThat(lookup.lookup(Intent.PRODUCT_INFO, simple(List.of(), List.of("RT-DT-005"))).outcome())
                .isEqualTo(Outcome.NOT_FOUND);
        System.out.println("BE32 BE22 PASS | exact SKU, exact-name priority, active filter, precise price and NULL stock");
    }

    private List<String> snapshot() {
        return runtime.queryForList("""
                SELECT jsonb_build_array(id,sku,name,category,price,stock_qty,attributes_json,is_active,created_at)::text
                FROM public.products ORDER BY id
                """, String.class);
    }

    private static void assertIdentity(JdbcTemplate jdbc, String role) {
        assertThat(jdbc.queryForObject("""
                SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                       host(inet_server_addr()) || ':' || inet_server_port()
                """, String.class)).isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private HttpResponse<String> get(String path, String... auth) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
        for (String value : auth) {
            request.header("Authorization", value);
        }
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode page(HttpResponse<String> response, int page, int size, boolean hasMore) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        var root = json.readTree(response.body());
        assertThat(root.size()).isEqualTo(4);
        assertThat(root.path("page").intValue()).isEqualTo(page);
        assertThat(root.path("pageSize").intValue()).isEqualTo(size);
        assertThat(root.path("hasMore").booleanValue()).isEqualTo(hasMore);
        assertThat(root.path("products").isArray()).isTrue();
        return root.path("products");
    }

    private void error(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(json.readTree(response.body()).path("code").asText()).isEqualTo(code);
    }

    private static JsonNode product(JsonNode items, String sku) {
        for (JsonNode item : items) {
            if (item.path("sku").asText().equals(sku)) {
                return item;
            }
        }
        throw new AssertionError("Expected synthetic item " + sku);
    }

    private static List<String> skus(JsonNode items) {
        var skus = new ArrayList<String>();
        items.forEach(item -> skus.add(item.path("sku").asText()));
        return skus;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
