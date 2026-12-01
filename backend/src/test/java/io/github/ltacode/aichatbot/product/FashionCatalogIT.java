package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.decision.DecisionResult;
import io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Entity;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType.COLOR;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType.PRODUCT;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.PRODUCT_INFO;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.PRODUCT_RECOMMENDATION;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.AUTO_REPLY;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.CLARIFY;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.HANDOFF;
import static io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome.NOT_FOUND;
import static io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome.RESOLVED;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "chatbot.ai-processing.enabled=false", "chatbot.decision.confidence-threshold=0.80"
})
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FashionCatalogIT {
    private static final String DB = "ai_chatbot_fashion_it";
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String IDENTITY = """
            SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                   host(inet_server_addr()) || ':' || inet_server_port()
            """;
    private static final String PRODUCT_INSERT = """
            INSERT INTO public.products(id,sku,name,category,price,stock_qty,attributes_json,is_active)
            VALUES (?,?,?,?,?,?,CAST(? AS jsonb),?)
            """;
    private static final String PUBLIC = "/api/v1/products";
    private static final String ADMIN = "/api/v1/admin/products";
    private static final String NAME = "Áo Mẫu PoC Một";

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate app;
    @Autowired private ProductLookupService lookup;
    @Autowired private AiDecisionProvider decisions;

    private final SlotExtractor slots = new SlotExtractor();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private UUID fashionId;
    private String adminBearer;

    @DynamicPropertySource
    static void guardTarget(DynamicPropertyRegistry unused) {
        if (!"yes".equals(System.getenv("FASHION_IT_APPROVED"))
                || !URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("FASHION_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Fashion IT requires the explicitly approved disposable target and identities");
        }
    }

    @BeforeAll
    void insertCommittedSyntheticFixtures() throws Exception {
        var fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE,
                Objects.requireNonNull(System.getenv("FASHION_FIXTURE_PASSWORD"), "Fixture credential required")));
        assertIdentity(app, APP);
        assertIdentity(fixture, FIXTURE);

        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/fashion/fashion-poc-v1.json"))) {
            var dataset = json.readTree(input);
            assertThat(dataset.path("classification").asText()).isEqualTo("SYNTHETIC_TEST_ONLY");
            var first = dataset.path("products").get(0);
            var second = dataset.path("products").get(1);
            fashionId = insert(fixture, first, "FP-001", NAME, true);
            insert(fixture, second, "FP-002", "Áo Mẫu PoC Hai", true);
            for (int n = 10; n < 31; n++) {
                insert(fixture, second, "FP-0" + n, "Áo Mẫu PoC Không Khớp " + n, true);
            }
            insert(fixture, first, "FP-990", "Áo Mẫu PoC Sau Giới Hạn", true);
            insert(fixture, first, "FP-991", "Áo Mẫu PoC Inactive", false);
        }
        assertThat(fixture.update(PRODUCT_INSERT, UUID.randomUUID(), "RT-PK-991", "Chuột Bluetooth PoC",
                "phu_kien", new BigDecimal("199000.00"), null,
                "{\"accessory_type\":\"Chuột\",\"connection\":\"Bluetooth\"}", true)).isEqualTo(1);
        assertThat(app.queryForObject("SELECT COUNT(id) FROM public.products", Integer.class)).isEqualTo(26);
        assertThat(app.queryForObject("SELECT sku FROM public.products WHERE id = ?", String.class, fashionId))
                .isEqualTo("FP-001");

        String email = "fashion-test-" + UUID.randomUUID() + "@example.invalid";
        String password = UUID.randomUUID().toString();
        var encoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
        assertThat(fixture.update("INSERT INTO public.staff_users(email,password_hash,role) VALUES (?,?,?)",
                email, encoder.encode(password), "ADMIN")).isEqualTo(1);

        var login = send("POST", "/api/v1/auth/login", null,
                json.createObjectNode().put("email", email).put("password", password).toString());
        assertThat(login.statusCode()).isEqualTo(200);
        String token = json.readTree(login.body()).path("accessToken").asText();
        assertThat(token.startsWith("st_")).isTrue();
        adminBearer = "Bearer " + token;
    }

    @Test
    void findsFashionByExactNameAndSkuWithoutChangingElectronicsFilters() {
        assertThat(find(PRODUCT_INFO, NAME, new Entity(PRODUCT, NAME)).products())
                .extracting(ProductFacts::sku).containsExactly("FP-001");
        var sku = find(PRODUCT_INFO, "Thông tin FP-001");
        assertThat(sku.outcome()).isEqualTo(RESOLVED);
        assertThat(sku.products()).extracting(ProductFacts::sku).containsExactly("FP-001");
        var electronics = find(PRODUCT_RECOMMENDATION, "Chuột Bluetooth dưới 200k");
        assertThat(electronics.products()).extracting(ProductFacts::sku).containsExactly("RT-PK-991");
        assertThat(electronics.products().getFirst().fashion()).isNull();
        assertThat(find(PRODUCT_RECOMMENDATION, "Chuột Bluetooth dưới 199k").outcome()).isEqualTo(NOT_FOUND);
    }

    @Test
    void appliesColorSizeAndPriceBeforeLimitAndExcludesInactive() {
        String query = "áo thun màu đen size L dưới 200k";
        var rows = find(PRODUCT_RECOMMENDATION, query, new Entity(COLOR, "đen"));
        assertThat(rows.products()).extracting(ProductFacts::sku).containsExactly("FP-001", "FP-990");
        assertThat(rows.truncated()).isFalse();
        assertThat(find(PRODUCT_RECOMMENDATION, "áo thun màu xanh", new Entity(COLOR, "xanh")).truncated()).isTrue();
        assertThat(find(PRODUCT_INFO, "FP-991").outcome()).isEqualTo(NOT_FOUND);
    }

    @Test
    void matchesBothMeasurementsInOneSizeAndClarifiesOverlapsOrIncompleteCharts() {
        var fit = find(PRODUCT_INFO, "FP-001 cao 160 cm nặng 50 kg");
        assertThat(fit.products().getFirst().fashion().size()).isEqualTo("M");
        assertThat(find(PRODUCT_INFO, "FP-001 cao 160 cm nặng 80 kg").outcome()).isEqualTo(NOT_FOUND);
        assertThat(find(PRODUCT_INFO, "FP-002 cao 170 cm nặng 60 kg").outcome()).isEqualTo(NOT_FOUND);
        assertThat(decide("FP-001 cao 170 cm nặng 65 kg").decision()).isEqualTo(CLARIFY);
        assertThat(decide("FP-001 cao 170 cm").decision()).isEqualTo(CLARIFY);
    }

    @Test
    void distinguishesExactPairZeroUnknownAndNoCrossVariantMatch() {
        var zero = decide("FP-001 màu đỏ size M còn hàng?", new Entity(COLOR, "đỏ"));
        assertThat(zero.decision()).isEqualTo(AUTO_REPLY);
        assertThat(new BotReplyRenderer().render(zero).content()).contains("đỏ / M", "màu–size: 0");
        var positive = decide("FP-001 màu đen size L còn hàng?", new Entity(COLOR, "đen"));
        assertThat(new BotReplyRenderer().render(positive).content()).contains("đen / L", "màu–size: 3");
        assertThat(decide("FP-001 màu đen size M còn không?", new Entity(COLOR, "đen")).decision()).isEqualTo(CLARIFY);
        assertThat(find(PRODUCT_INFO, "FP-001 màu đỏ size L", new Entity(COLOR, "đỏ")).outcome()).isEqualTo(NOT_FOUND);
        assertThat(decide("FP-001 còn hàng?").decision()).isEqualTo(AUTO_REPLY);
    }

    @Test
    void keepsHumanOverrideAndLowConfidenceAheadOfLookup() {
        String text = "FP-001 size M, cho tôi gặp nhân viên.";
        var handoff = decisions.decide(text, analysis(PRODUCT_INFO, "0.10"));
        assertThat(handoff.decision()).isEqualTo(HANDOFF);
        assertThat(handoff.reasonCode()).isEqualTo(ReasonCode.HUMAN_SUPPORT_REQUESTED);
        var low = decisions.decide("FP-001 size M", analysis(PRODUCT_INFO, "0.79"));
        assertThat(low.decision()).isEqualTo(CLARIFY);
        assertThat(low.reasonCode()).isEqualTo(ReasonCode.LOW_CONFIDENCE);
    }

    @Test
    void existingHttpCatalogAndAdminDoNotExposeOrMutateFashionRows() throws Exception {
        var publicRows = getProducts(PUBLIC, null);
        assertThat(publicRows.size()).isEqualTo(1);
        assertThat(publicRows.get(0).path("sku").asText()).isEqualTo("RT-PK-991");
        assertThat(publicRows.get(0).path("attributes").has("fashion")).isFalse();
        assertThat(getProducts(PUBLIC + "?q=FP-001", null).isEmpty()).isTrue();

        var adminRows = getProducts(ADMIN, adminBearer);
        assertThat(adminRows.size()).isEqualTo(1);
        assertThat(adminRows.get(0).path("sku").asText()).isEqualTo("RT-PK-991");
        assertThat(getProducts(ADMIN + "?q=FP-001", adminBearer).isEmpty()).isTrue();
        var patch = send("PATCH", ADMIN + "/" + fashionId, adminBearer, "{\"isActive\":false}");
        assertThat(patch.statusCode()).isEqualTo(404);
        assertThat(json.readTree(patch.body()).path("code").asText()).isEqualTo("NOT_FOUND");
        assertThat(app.queryForObject("SELECT is_active FROM public.products WHERE id = ?", Boolean.class, fashionId))
                .isTrue();

        var create = send("POST", ADMIN, adminBearer, "{\"sku\":\"FP-998\",\"name\":\"Fashion PoC\"}");
        assertThat(create.statusCode()).isEqualTo(400);
        assertThat(send("GET", PUBLIC + "?category=ao_thun", null, null).statusCode()).isEqualTo(400);
    }

    private static UUID insert(JdbcTemplate db, JsonNode row, String sku, String name, boolean active) {
        UUID id = UUID.randomUUID();
        var attributes = row.path("attributes_json");
        assertThat(FashionProductFacts.read(attributes.get("fashion"))).isNotNull();
        var stock = row.path("stock_qty");
        assertThat(db.update(PRODUCT_INSERT, id, sku, name, row.path("category").asText(), row.path("price").decimalValue(),
                stock.isNull() ? null : stock.intValue(), attributes.toString(), active)).isEqualTo(1);
        return id;
    }

    private static void assertIdentity(JdbcTemplate jdbc, String role) {
        assertThat(jdbc.queryForObject(IDENTITY, String.class)).isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private ProductLookupResult find(Intent intent, String text, Entity... entities) {
        return lookup.lookup(intent, slots.extract(text, analysis(intent, "0.90", entities)));
    }

    private DecisionResult decide(String text, Entity... entities) {
        return decisions.decide(text, analysis(PRODUCT_INFO, "0.90", entities));
    }

    private static MlAnalysis analysis(Intent intent, String confidence, Entity... entities) {
        return new MlAnalysis(intent, new BigDecimal(confidence), "fashion-synthetic-test", List.of(entities));
    }

    private JsonNode getProducts(String path, String authorization) throws Exception {
        var response = send("GET", path, authorization, null);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body()).path("products");
    }

    private HttpResponse<String> send(String method, String path, String authorization, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        return http.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
