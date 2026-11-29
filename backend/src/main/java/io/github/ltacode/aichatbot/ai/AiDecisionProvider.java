package io.github.ltacode.aichatbot.ai;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import java.util.UUID;

public interface AiDecisionProvider {
    PredictionDecision decide(UUID messageId, MlAnalysis analysis);
}
