package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.List;
import java.util.UUID;

public record FaqMatchResult(Intent originalIntent, IntentCode mappedIntent, List<FaqSubtopic> candidates,
                             Outcome outcome, Evidence evidence) {
    public FaqMatchResult {
        candidates = List.copyOf(candidates);
    }

    public enum Outcome {
        INVALID_INPUT, UNSUPPORTED_INTENT, PERSONAL_CASE, UNRESOLVED_CONTEXT,
        SUBTOPIC_NOT_RECOGNIZED, UNSUPPORTED_SUBTOPIC, AMBIGUOUS_SUBTOPIC, MULTIPLE_TOPICS,
        FAQ_NOT_AVAILABLE, CATALOG_INCONSISTENCY, UNUSABLE_TEMPLATE, DATABASE_FAILURE, MATCHED
    }

    public record Evidence(UUID id, IntentCode intent, FaqSubtopic subtopic, String answerTemplate) {
        public static boolean isUsableTemplate(String text) {
            return CustomerText.valid(text) && text.indexOf('{') < 0 && text.indexOf('}') < 0
                    && !text.contains("<%") && !text.contains("%>")
                    && text.codePoints().noneMatch(cp -> Character.isISOControl(cp)
                            && cp != '\t' && cp != '\r' && cp != '\n');
        }

        @Override
        public String toString() {
            return "FaqEvidence[id=" + id + ", intent=" + intent + ", subtopic=" + subtopic + "]";
        }
    }
}
