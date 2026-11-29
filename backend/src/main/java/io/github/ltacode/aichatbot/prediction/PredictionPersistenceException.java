package io.github.ltacode.aichatbot.prediction;

public final class PredictionPersistenceException extends RuntimeException {
    public enum Kind {
        INVALID_INPUT, INVALID_PREDICTION, INVALID_DECISION, CONFIDENCE_PRECISION,
        MESSAGE_NOT_FOUND, INVALID_MESSAGE_SENDER, UNKNOWN_MODEL_VERSION, CONFLICTING_PREDICTION, DATABASE_FAILURE
    }

    private final Kind kind;
    private final boolean retryable;

    PredictionPersistenceException(Kind kind) {
        this(kind, false);
    }

    PredictionPersistenceException(Kind kind, boolean retryable) {
        super("Prediction persistence failed: " + kind);
        this.kind = kind;
        this.retryable = retryable;
    }

    public Kind kind() {
        return kind;
    }

    public boolean retryable() {
        return retryable;
    }
}
