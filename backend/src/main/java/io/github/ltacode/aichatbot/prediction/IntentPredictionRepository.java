package io.github.ltacode.aichatbot.prediction;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IntentPredictionRepository extends JpaRepository<IntentPrediction, UUID> {
    Optional<IntentPrediction> findByMessageId(UUID messageId);

    boolean existsByMessageId(UUID messageId);

    @Modifying
    @Query(value = """
            INSERT INTO public.intent_predictions (message_id, model_version_id, intent_code, confidence, decision)
            VALUES (:messageId, :modelVersionId, :intent, :confidence, :decision)
            ON CONFLICT ON CONSTRAINT intent_predictions_message_id_key DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("messageId") UUID messageId, @Param("modelVersionId") UUID modelVersionId,
                       @Param("intent") String intent, @Param("confidence") BigDecimal confidence,
                       @Param("decision") String decision);
}
