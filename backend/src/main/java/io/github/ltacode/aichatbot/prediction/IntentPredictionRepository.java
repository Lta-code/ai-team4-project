package io.github.ltacode.aichatbot.prediction;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntentPredictionRepository extends JpaRepository<IntentPrediction, UUID> {
    Optional<IntentPrediction> findByMessageId(UUID messageId);
}
