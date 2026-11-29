package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.EntityMention;
import java.util.ArrayList;
import java.util.List;

final class SlotEntities {
    // These limits also bound callers that construct MlAnalysis outside the 64 KiB BE-18 wire boundary.
    private static final int MAX_ENTITIES = 2_500;
    private static final int MAX_ENTITY_TEXT_UNITS = 65_536;

    private SlotEntities() { }

    static List<EntityMention> read(String customerText, String normalizedText, MlAnalysis analysis) {
        if (analysis == null || analysis.intent() == null || analysis.entities().size() > MAX_ENTITIES) {
            throw new IllegalArgumentException("Invalid slot analysis input");
        }
        var mentions = new ArrayList<EntityMention>(analysis.entities().size());
        int remainingUnits = MAX_ENTITY_TEXT_UNITS;
        for (var entity : analysis.entities()) {
            if (entity.type() == null || !SlotText.valid(entity.text()) || entity.text().length() > remainingUnits) {
                throw new IllegalArgumentException("Invalid slot entity input");
            }
            remainingUnits -= entity.text().length();
            String term = SlotText.normalize(entity.text());
            mentions.add(new EntityMention(entity.type(), entity.text(), term, customerText.contains(entity.text())
                    && SlotText.nextMention(normalizedText, term, 0) >= 0));
        }
        return List.copyOf(mentions);
    }
}
