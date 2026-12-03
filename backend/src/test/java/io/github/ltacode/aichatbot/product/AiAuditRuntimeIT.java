package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** Opt-in audit collector. Reads business data and executes the production read-only decision path. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "chatbot.ai-processing.enabled=false")
@ActiveProfiles({"local", "phobert"})
@EnabledIfEnvironmentVariable(named = "RUN_ATELIER_AI_AUDIT", matches = "true")
class AiAuditRuntimeIT {
    @Autowired ObjectMapper json;
    @Autowired MlHttpClient ml;
    @Autowired AiDecisionProvider provider;
    @Autowired JdbcClient db;

    @Test
    void collectRealModelSlotsDatabaseDecisionAndRenderer() throws Exception {
        var output = new LinkedHashMap<String, Object>();
        for (String table : new String[]{"products", "faqs", "model_versions"}) {
            // Table names are a fixed allowlist. Accounts, credentials and chat tables are excluded.
            var rows = db.sql("SELECT row_to_json(t)::text FROM public." + table + " t")
                    .query(String.class).list();
            var snapshot = new ArrayList<Object>();
            for (var row : rows) snapshot.add(json.readTree(row));
            output.put(table, snapshot);
        }
        var results = new ArrayList<Map<String, Object>>();
        var cases = json.readTree(Path.of(System.getenv().getOrDefault("AI_AUDIT_INPUT", "target/ai-audit-cases.json")).toFile());
        for (var test : cases) {
            var row = new LinkedHashMap<String, Object>();
            row.put("id", test.path("id").asText());
            row.put("input", test.path("input").asText());
            try {
                var analysis = ml.analyze(test.path("input").asText());
                row.put("model", analysis);
                var slots = new SlotExtractor().extract(test.path("input").asText(), analysis);
                row.put("slots", slots);
                var decision = provider.decide(test.path("input").asText(), analysis);
                row.put("decision", decision);
                row.put("effectiveBusinessAction", decision.effectiveIntent());
                if (decision.evidence() instanceof io.github.ltacode.aichatbot.decision.DecisionResult.ProductEvidence evidence) {
                    row.put("normalizedBusinessCriteria", evidence.slots());
                }
                row.put("renderer", new BotReplyRenderer().render(decision));
                row.put("execution", "EXECUTED_REAL_MODEL_DB");
            } catch (Exception error) {
                row.put("execution", "ERROR");
                row.put("errorType", error.getClass().getSimpleName());
            }
            results.add(row);
            output.put("traces", results);
            json.writerWithDefaultPrettyPrinter().writeValue(Path.of(System.getenv().getOrDefault("AI_AUDIT_OUTPUT", "target/ai-audit-layers.json")).toFile(), output);
        }
        System.out.println("AUDIT_COLLECTED=" + results.size());
    }
}
