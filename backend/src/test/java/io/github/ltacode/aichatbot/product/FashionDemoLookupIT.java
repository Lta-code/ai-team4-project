package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Entity;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType.PRODUCT;
import static io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "chatbot.ai-processing.enabled=false", "chatbot.decision.confidence-threshold=0.80"
})
@ActiveProfiles("test")
class FashionDemoLookupIT {
    private static final String DB = "ai_chatbot_fashion_lookup_it";
    private static final String APP = DB + "_app";
    private static JsonNode source;

    @LocalServerPort private int port;
    @Autowired private JdbcClient jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private ProductLookupService lookup;
    @Autowired private AiDecisionProvider bot;
    private final SlotExtractor slots = new SlotExtractor();

    @DynamicPropertySource
    static void guard(DynamicPropertyRegistry unused) {
        if (!"yes".equals(System.getenv("FASHION_LOOKUP_IT_APPROVED"))
                || !("jdbc:postgresql://127.0.0.1:5432/" + DB).equals(System.getenv("DB_URL"))
                || !APP.equals(System.getenv("DB_USERNAME"))) {
            throw new IllegalStateException("Fashion lookup IT requires its approved disposable database and runtime role");
        }
    }

    @BeforeAll
    static void readSource() throws Exception {
        source = new ObjectMapper().readTree(Path.of("scripts", "seed", "fashion", "fashion-demo-v1.0.0.json").toFile())
                .path("source");
        assertThat(source.path("products")).hasSize(30);
        assertThat(source.path("aliases")).hasSize(60);
    }

    @Test
    void findsAllTenFashionCategoriesAndAllThirtyProductSkus() {
        String identity = jdbc.sql("SELECT current_database() || '/' || current_user").query(String.class).single();
        assertThat(identity).isEqualTo(DB + "/" + APP);
        var categories = new HashSet<String>();
        for (var product : source.path("products")) {
            categories.add(product.path("category").asText());
            String sku = sku(product.path("product_id").asText());
            var result = find(Intent.PRODUCT_INFO, "Giá " + sku + " là bao nhiêu?");
            assertThat(result.outcome()).as(sku).isEqualTo(RESOLVED);
            assertThat(result.products()).extracting(ProductFacts::sku).containsExactly(sku);
        }
        assertThat(categories).hasSize(10);
        for (String category : categories) {
            Set<String> expected = new HashSet<>();
            source.path("products").forEach(p -> {
                if (category.equals(p.path("category").asText())) expected.add(sku(p.path("product_id").asText()));
            });
            var result = find(Intent.PRODUCT_RECOMMENDATION, "Danh mục " + category);
            assertThat(result.outcome()).as(category).isEqualTo(RECOMMENDATION_RESULTS);
            assertThat(result.products()).extracting(ProductFacts::sku).containsExactlyInAnyOrderElementsOf(expected);
        }
        System.out.println("CR03 CATEGORY SKU PASS | 10 exact categories and 30 exact SKUs");
    }

    @Test
    void resolvesAllSixtyAliasesFromCommittedDataAfterNormalization() {
        for (var row : source.path("aliases")) {
            var alias = row.path("alias").asText();
            var input = Normalizer.normalize(alias.toUpperCase(Locale.ROOT), Normalizer.Form.NFD).replace(" ", "\u00a0  ");
            var result = find(Intent.PRODUCT_INFO, "Giá " + input + " là bao nhiêu?", new Entity(PRODUCT, input));
            assertThat(result.outcome()).as(alias).isEqualTo(RESOLVED);
            assertThat(result.products()).as(alias).extracting(ProductFacts::sku)
                    .containsExactly(sku(row.path("product_id").asText()));
        }
        System.out.println("CR03 ALIAS PASS | 60/60 exact aliases | NFC, uppercase input and mixed whitespace");
    }

    @Test
    void preservesSkuAndExactCanonicalNamePriorityAndDoesNotSubstituteAFilteredName() {
        String name = "Áo thun nam Regular Logo";
        assertThat(find(Intent.PRODUCT_INFO, "Giá " + name, new Entity(PRODUCT, name)).products())
                .extracting(ProductFacts::sku).containsExactly("FP-001");
        assertThat(find(Intent.PRODUCT_INFO, name + " dưới 100k", new Entity(PRODUCT, name)).outcome())
                .isEqualTo(NOT_FOUND);
        String sport = "Áo thun nam thể thao Promax-S1";
        assertThat(find(Intent.PRODUCT_INFO, "Giá " + sport, new Entity(PRODUCT, sport)).products())
                .extracting(ProductFacts::sku).containsExactly("FP-025");
        var alias = new Entity(PRODUCT, "tee boxy");
        assertThat(find(Intent.PRODUCT_INFO, "Giá FP-002 tee boxy", alias).outcome()).isEqualTo(RESOLVED);
        assertThat(find(Intent.PRODUCT_INFO, "Giá FP-001 tee boxy", alias).outcome()).isEqualTo(CONFLICTING_REFERENCES);
        System.out.println("CR03 PRIORITY PASS | SKU/name before aliases | no substitute | P025 exact name");
    }

    @Test
    void asksToClarifyAmbiguousAliasesFiltersBeforeLimitAndSkipsInactiveRows() {
        var alias = new Entity(PRODUCT, "cr03 alias limit");
        var result = find(Intent.PRODUCT_INFO, "Giá cr03 alias limit", alias);
        assertThat(result.outcome()).isEqualTo(AMBIGUOUS_IDENTITY);
        assertThat(result.truncated()).isTrue();
        assertThat(bot.decide("Giá cr03 alias limit", analysis(Intent.PRODUCT_INFO, alias)).decision())
                .isEqualTo(PredictionDecision.CLARIFY);
        var filtered = find(Intent.PRODUCT_INFO, "cr03 alias limit dưới 200k", alias);
        assertThat(filtered.outcome()).isEqualTo(RESOLVED);
        assertThat(filtered.products()).extracting(ProductFacts::sku).containsExactly("FP-999");
        assertThat(find(Intent.PRODUCT_INFO, "Giá cr03 alias inactive", new Entity(PRODUCT, "cr03 alias inactive")).outcome())
                .isEqualTo(NOT_FOUND);
        assertThat(find(Intent.PRODUCT_INFO, "Giá tee bxoy", new Entity(PRODUCT, "tee bxoy")).outcome())
                .isEqualTo(NOT_FOUND);
        System.out.println("CR03 NEGATIVE PASS | ambiguity clarifies | filters precede LIMIT | inactive skipped | no fuzzy match");
    }

    @Test
    void preservesElectronicsLookupAndPublicAdminHttpCatalogIsolation() throws Exception {
        var electronics = find(Intent.PRODUCT_RECOMMENDATION, "Chuột Bluetooth dưới 350k");
        assertThat(electronics.products()).extracting(ProductFacts::sku).containsExactly("RT-PK-001");
        try (var http = HttpClient.newHttpClient()) {
            var loginBody = json.createObjectNode().put("email", System.getenv("FASHION_LOOKUP_ADMIN_EMAIL"))
                    .put("password", System.getenv("FASHION_LOOKUP_ADMIN_PASSWORD")).toString();
            var login = http.send(request("/api/v1/auth/login").header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(loginBody)).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(login.statusCode()).isEqualTo(200);
            String token = json.readTree(login.body()).path("accessToken").asText();
            assertThat(token.startsWith("st_")).isTrue();
            assertCatalog(http, "/api/v1/products", null);
            assertCatalog(http, "/api/v1/admin/products", token);
        }
        System.out.println("CR03 ISOLATION PASS | Public/Admin HTTP see 28 electronics, no Fashion by list or alias");
    }

    private void assertCatalog(HttpClient http, String path, String token) throws Exception {
        assertThat(catalog(http, path, token)).hasSize(28).allSatisfy(
                row -> assertThat(row.path("sku").asText()).startsWith("RT-"));
        assertThat(catalog(http, path + "?q=FP-001", token)).isEmpty();
        assertThat(catalog(http, path + "?q=tee%20boxy", token)).isEmpty();
    }

    private JsonNode catalog(HttpClient http, String path, String token) throws Exception {
        var request = request(path);
        if (token != null) request.header("Authorization", "Bearer " + token);
        var response = http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body()).path("products");
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
    }

    private ProductLookupResult find(Intent intent, String text, Entity... entities) {
        return lookup.lookup(intent, slots.extract(text, analysis(intent, entities)));
    }

    private static MlAnalysis analysis(Intent intent, Entity... entities) {
        return new MlAnalysis(intent, new BigDecimal("0.90"), "cr03-synthetic-analysis", List.of(entities));
    }

    private static String sku(String id) {
        return "FP-" + id.substring(1);
    }
}
