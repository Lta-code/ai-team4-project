package io.github.ltacode.aichatbot.training;

import io.github.ltacode.aichatbot.intent.IntentCode;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "training_examples")
public class TrainingExample {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "text", nullable = false, columnDefinition = "text")
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(name = "intent_code", nullable = false, length = 40)
    private IntentCode intentCode;

    @Convert(converter = DatasetSplitConverter.class)
    @Column(name = "split", nullable = false, length = 12)
    private DatasetSplit split;

    @Convert(converter = TrainingSourceTypeConverter.class)
    @Column(name = "source_type", nullable = false, length = 20)
    private TrainingSourceType sourceType;

    @Column(name = "consent_verified", nullable = false)
    private Boolean consentVerified = false;

    @Column(name = "dataset_version", nullable = false, length = 40)
    private String datasetVersion;

    public TrainingExample() {
    }

    public UUID getId() {
        return id;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public IntentCode getIntentCode() {
        return intentCode;
    }

    public void setIntentCode(IntentCode intentCode) {
        this.intentCode = intentCode;
    }

    public DatasetSplit getSplit() {
        return split;
    }

    public void setSplit(DatasetSplit split) {
        this.split = split;
    }

    public TrainingSourceType getSourceType() {
        return sourceType;
    }

    public void setSourceType(TrainingSourceType sourceType) {
        this.sourceType = sourceType;
    }

    public Boolean getConsentVerified() {
        return consentVerified;
    }

    public void setConsentVerified(Boolean consentVerified) {
        this.consentVerified = consentVerified;
    }

    public String getDatasetVersion() {
        return datasetVersion;
    }

    public void setDatasetVersion(String datasetVersion) {
        this.datasetVersion = datasetVersion;
    }
}
