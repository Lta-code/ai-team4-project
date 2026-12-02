package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.decision.DecisionResult;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in read-only QA against real checkpoint + demo PostgreSQL. Never provisions fixtures or changes DB. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "chatbot.ai-processing.enabled=false")
@ActiveProfiles({"local", "phobert"})
@EnabledIfEnvironmentVariable(named = "RUN_PHOBERT_BUSINESS_QA", matches = "true")
class PhobertBusinessRuntimeIT {
    @Autowired MlHttpClient ml;
    @Autowired AiDecisionProvider provider;
    @Autowired ObjectMapper json;
    @Value("${chatbot.ml.base-url}") String mlOrigin;
    @Value("${spring.datasource.url}") String dbUrl;

    @Test
    void traceModelExtractionCriteriaLookupDecisionAndRenderer() throws Exception {
        assertThat(dbUrl).isEqualTo("jdbc:postgresql://127.0.0.1:5432/ai_chatbot_dev");
        var cases = json.readTree(Path.of("src/test/resources/business-qa-cases.json").toFile());
        var results = new ArrayList<Map<String, Object>>();
        var requiredFailures = new ArrayList<String>();
        var extractor = new SlotExtractor();
        try (var http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build()) {
            for (var test : cases) {
                var row = new LinkedHashMap<String, Object>();
                row.put("id", test.path("id").asText()); row.put("group", test.path("group").asText());
                row.put("objective", test.path("objective").asText());
                row.put("preconditions", test.path("preconditions").asText()); row.put("input", test.path("input").asText());
                row.put("expected", test.path("expected")); row.put("level", test.path("level").asText());
                try {
                    String text = test.path("input").asText();
                    var request = HttpRequest.newBuilder(URI.create(mlOrigin + "/v1/analyze"))
                            .header("Content-Type", "application/json").timeout(java.time.Duration.ofSeconds(15))
                            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("text", text)))).build();
                    var response = http.send(request, HttpResponse.BodyHandlers.ofString());
                    assertThat(response.statusCode()).isEqualTo(200);
                    var wire = json.readTree(response.body()); row.put("rawInference", wire);
                    boolean component = test.path("level").asText().equals("COMPONENT");
                    boolean modelPass = wire.path("intent").asText().equals(test.path("expectedModelIntent").asText());
                    if (test.has("expectedEntities")) {
                        for (var expected : test.path("expectedEntities")) {
                            boolean found = false;
                            for (var entity : wire.path("entities")) if (entity.equals(expected)) found = true;
                            modelPass &= found;
                        }
                    }
                    row.put("modelStatus", component ? "NOT_APPLICABLE" : modelPass ? "PASS" : "FAIL");
                    row.put("expectedModelIntent", test.path("expectedModelIntent").asText());
                    MlAnalysis analysis = component
                            ? new MlAnalysis(MlAnalysis.Intent.valueOf(test.path("expectedModelIntent").asText()),
                                    new BigDecimal(test.path("score").asText("0.98")), "synthetic-component-fixture", List.of())
                            : ml.analyze(text);
                    row.put("businessAnalysisSource", component ? "EXPLICIT_SYNTHETIC_COMPONENT" : "REAL_PhoBERT");
                    var slots = extractor.extract(text, analysis); row.put("javaSlots", slots);
                    try { row.put("businessCriteria", ProductLookupCriteria.from(slots)); }
                    catch (IllegalArgumentException | ArithmeticException invalid) { row.put("businessCriteria", "INVALID_OR_AMBIGUOUS"); }
                    var decision = provider.decide(text, analysis);
                    row.put("decision", decision.decision()); row.put("reason", decision.reasonCode()); row.put("evidence", decision.evidence());
                    var rendered = new BotReplyRenderer().render(decision); row.put("renderStatus", rendered.status());
                    row.put("response", rendered.content());
                    var failures = new ArrayList<String>();
                    var responseFailures = new ArrayList<String>();
                    boolean accepted = false;
                    for (var value : test.path("expected").path("decisions")) if (value.asText().equals(decision.decision().name())) accepted = true;
                    if (!accepted) failures.add("decision");
                    for (var term : test.path("expected").path("contains")) {
                        if (rendered.content() == null || !rendered.content().contains(term.asText())) responseFailures.add("response:" + term.asText());
                    }
                    var fields = test.path("expected").path("slots").fields();
                    var fashion = json.valueToTree(slots.fashion());
                    while (fields.hasNext()) {
                        var field = fields.next();
                        var actual = fashion.path(field.getKey());
                        boolean same = actual.isNumber()
                                ? actual.decimalValue().compareTo(new BigDecimal(field.getValue().asText())) == 0
                                : actual.asText().equals(field.getValue().asText());
                        if (!same) failures.add("slot:" + field.getKey());
                    }
                    if (decision.evidence() instanceof DecisionResult.ProductEvidence evidence) {
                        for (var product : evidence.lookup().products()) {
                            var expected = test.path("expected");
                            if (expected.has("maxPrice") && product.price().compareTo(expected.path("maxPrice").decimalValue()) > 0) failures.add("over_budget");
                            if (expected.has("minPrice") && product.price().compareTo(expected.path("minPrice").decimalValue()) < 0) failures.add("under_min_price");
                        }
                    }
                    if (decision.decision() != io.github.ltacode.aichatbot.prediction.PredictionDecision.HANDOFF
                            && rendered.status() != BotReplyRenderer.Status.RENDERED) responseFailures.add("missing_response");
                    row.put("businessStatus", failures.isEmpty() ? "PASS" : "FAIL"); row.put("failures", failures);
                    row.put("responseStatus", !responseFailures.isEmpty() ? "FAIL" : rendered.content() == null ? "NOT_RUN_HANDOFF_NOTICE" : "PASS");
                    row.put("responseFailures", responseFailures);
                    if ((!failures.isEmpty() || !responseFailures.isEmpty()) && test.path("mandatory").asBoolean()) requiredFailures.add(test.path("id").asText());
                } catch (Exception | AssertionError failure) {
                    row.put("businessStatus", "FAIL"); row.put("errorType", failure.getClass().getSimpleName());
                    if (test.path("mandatory").asBoolean()) requiredFailures.add(test.path("id").asText());
                }
                results.add(row);
            }
        }
        Path output = Path.of("target/business-runtime.json");
        json.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), results);
        System.out.println("BUSINESS_QA cases=" + results.size() + " mandatoryFailures=" + requiredFailures + " evidence=" + output);
        assertThat(requiredFailures).isEmpty();
    }
}
