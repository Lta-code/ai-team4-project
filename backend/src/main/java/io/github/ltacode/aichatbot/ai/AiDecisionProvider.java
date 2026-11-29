package io.github.ltacode.aichatbot.ai;

import io.github.ltacode.aichatbot.decision.DecisionResult;
import io.github.ltacode.aichatbot.ml.MlAnalysis;

public interface AiDecisionProvider {
    DecisionResult decide(String customerText, MlAnalysis analysis);
}
