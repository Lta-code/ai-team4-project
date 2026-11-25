package io.github.ltacode.aichatbot.prediction;

import io.github.ltacode.aichatbot.intent.IntentCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "intent_predictions")
public class IntentPrediction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @Column(name = "model_version_id", nullable = false)
    private UUID modelVersionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "intent_code", nullable = false, length = 40)
    private IntentCode intentCode;

    @Column(name = "confidence", nullable = false, precision = 6, scale = 5)
    private BigDecimal confidence;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 20)
    private PredictionDecision decision;

    @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone")
    private Instant createdAt;

    public IntentPrediction() {
    }

    @PrePersist
    void initializeTimestamps() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (createdAt == null) createdAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getMessageId() {
        return messageId;
    }

    public void setMessageId(UUID messageId) {
        this.messageId = messageId;
    }

    public UUID getModelVersionId() {
        return modelVersionId;
    }

    public void setModelVersionId(UUID modelVersionId) {
        this.modelVersionId = modelVersionId;
    }

    public IntentCode getIntentCode() {
        return intentCode;
    }

    public void setIntentCode(IntentCode intentCode) {
        this.intentCode = intentCode;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public void setConfidence(BigDecimal confidence) {
        this.confidence = confidence;
    }

    public PredictionDecision getDecision() {
        return decision;
    }

    public void setDecision(PredictionDecision decision) {
        this.decision = decision;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
