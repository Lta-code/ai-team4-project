package io.github.ltacode.aichatbot.prediction;

import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.model.ModelVersionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import static io.github.ltacode.aichatbot.prediction.PredictionPersistenceException.Kind.*;

@Service
@Profile("(local | test) & !migration")
public class PredictionPersistenceService {
    private static final int CONFIDENCE_SCALE = 5;
    private static final int MAX_MODEL_VERSION_SCALARS = 40;
    private static final Pattern BLANK = Pattern.compile("\\p{IsWhite_Space}*");
    private static final Set<String> RETRYABLE_SQL_STATES = Set.of("40001", "40P01", "55P03");

    private final MessageRepository messages;
    private final ModelVersionRepository models;
    private final IntentPredictionRepository predictions;
    private final TransactionTemplate transaction;

    public PredictionPersistenceService(MessageRepository messages, ModelVersionRepository models,
                                        IntentPredictionRepository predictions, PlatformTransactionManager manager) {
        this.messages = messages;
        this.models = models;
        this.predictions = predictions;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.transaction.setTimeout(5);
    }

    public Result persist(UUID messageId, MlAnalysis analysis, PredictionDecision decision) {
        if (messageId == null || analysis == null) {
            throw new PredictionPersistenceException(INVALID_INPUT);
        }
        if (decision == null) {
            throw new PredictionPersistenceException(INVALID_DECISION);
        }
        if (analysis.intent() == null || !validVersion(analysis.modelVersion())) {
            throw new PredictionPersistenceException(INVALID_PREDICTION);
        }
        BigDecimal confidence = normalizeConfidence(analysis.confidence());
        StoredPredictionIntent intent = StoredPredictionIntent.valueOf(analysis.intent().name());

        try {
            return transaction.execute(status -> persistPrediction(messageId, analysis.modelVersion(), intent, confidence, decision));
        } catch (DataAccessException | TransactionException failure) {
            throw new PredictionPersistenceException(DATABASE_FAILURE, retryableDatabaseFailure(failure));
        }
    }

    private static boolean retryableDatabaseFailure(Throwable failure) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null
                    && RETRYABLE_SQL_STATES.contains(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private Result persistPrediction(UUID messageId, String version, StoredPredictionIntent intent,
                                     BigDecimal confidence, PredictionDecision decision) {
        SenderType sender = messages.findSenderTypeById(messageId)
                .orElseThrow(() -> new PredictionPersistenceException(MESSAGE_NOT_FOUND));
        if (sender != SenderType.CUSTOMER) {
            throw new PredictionPersistenceException(INVALID_MESSAGE_SENDER);
        }
        UUID modelId = models.findIdByVersion(version)
                .orElseThrow(() -> new PredictionPersistenceException(UNKNOWN_MODEL_VERSION));

        int inserted = predictions.insertIfAbsent(messageId, modelId, intent.name(), confidence, decision.name());
        // Under READ COMMITTED this statement sees the winner even if the insert waited for its commit.
        IntentPrediction prediction = predictions.findByMessageId(messageId)
                .orElseThrow(() -> new PredictionPersistenceException(DATABASE_FAILURE));
        if (inserted == 0 && (!modelId.equals(prediction.getModelVersionId()) || intent != prediction.getIntentCode()
                || confidence.compareTo(prediction.getConfidence()) != 0 || decision != prediction.getDecision())) {
            throw new PredictionPersistenceException(CONFLICTING_PREDICTION);
        }
        return new Result(prediction.getId(), prediction.getMessageId(), prediction.getModelVersionId(),
                prediction.getIntentCode(), prediction.getConfidence(), prediction.getDecision(), prediction.getCreatedAt(), inserted == 1);
    }

    private static BigDecimal normalizeConfidence(BigDecimal confidence) {
        if (confidence == null || confidence.signum() < 0 || confidence.compareTo(BigDecimal.ONE) > 0) {
            throw new PredictionPersistenceException(INVALID_PREDICTION);
        }
        // Keep the original score for decisions; only the NUMERIC(6,5) audit value is rounded.
        // Avoid constructing a huge power of ten for an arbitrarily small valid decimal.
        return confidence.compareTo(new BigDecimal("0.000005")) < 0
                ? BigDecimal.ZERO.setScale(CONFIDENCE_SCALE)
                : confidence.setScale(CONFIDENCE_SCALE, RoundingMode.HALF_UP);
    }

    private static boolean validVersion(String version) {
        return version != null && version.codePointCount(0, version.length()) <= MAX_MODEL_VERSION_SCALARS
                && !BLANK.matcher(version).matches() && !"active".equals(version)
                && version.codePoints().noneMatch(cp -> cp == 0 || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    public record Result(UUID id, UUID messageId, UUID modelVersionId, StoredPredictionIntent intent,
                         BigDecimal confidence, PredictionDecision decision, Instant createdAt, boolean created) { }
}
