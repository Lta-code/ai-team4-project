package io.github.ltacode.aichatbot.product;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

class LegacyProductIdentityTest {
    @Test void thirtyVerifiedDatabaseMappingsNeverGuessFromDigits() throws Exception {
        var oracle = new ObjectMapper().readTree(getClass().getResourceAsStream("/fp12-oracle.json"));
        Map<String,List<String>> verified = new HashMap<>();
        oracle.forEach(p -> verified.put(p.path("legacy").asText(),List.of(p.path("sku").asText())));
        for (var p : oracle) {
            assertEquals("Giá " + p.path("sku").asText(), LegacyProductIdentity.translate("Giá " + p.path("legacy").asText(),verified));
        }
        assertEquals("FP-027", LegacyProductIdentity.translate("P001", Map.of("P001",List.of("FP-027"))));
    }
    @Test void unknownDisabledOrAmbiguousLegacyDoesNotGuess() {
        assertThrows(IllegalArgumentException.class, () -> LegacyProductIdentity.translate("P999",Map.of()));
        assertThrows(IllegalArgumentException.class, () -> LegacyProductIdentity.translate("P001",Map.of("P001",List.of("FP-001","FP-002"))));
        assertEquals("FP-001 P0010 XP001", LegacyProductIdentity.translate("FP-001 P0010 XP001",Map.of()));
    }
}
