package io.github.ltacode.aichatbot.prediction;

import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.model.ModelVersionRepository;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static io.github.ltacode.aichatbot.prediction.PredictionPersistenceException.Kind.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PredictionPersistenceServiceTest {
    @Test
    void quantizesRealConfidenceOnlyAtPersistenceBoundary() {
        openTransaction();
        stubMessageAndModel();
        var rounded = new BigDecimal("0.99755");
        var row = persisted();
        row.setConfidence(rounded);
        when(predictions.insertIfAbsent(messageId, modelId, "FALLBACK", rounded, "CLARIFY")).thenReturn(1);
        when(predictions.findByMessageId(messageId)).thenReturn(Optional.of(row));
        var analysis = analysis(VERSION, new BigDecimal("0.9975520968437195"));
        assertThat(service().persist(messageId, analysis, PredictionDecision.CLARIFY).confidence()).isEqualTo(rounded);
        assertThat(analysis.confidence()).isEqualByComparingTo("0.9975520968437195");
        verify(predictions).insertIfAbsent(messageId, modelId, "FALLBACK", rounded, "CLARIFY");
    }

    private static final String VERSION = "fixture-model";
    private static final BigDecimal STORED = new BigDecimal("0.12500");
    private final UUID messageId = UUID.randomUUID();
    private final UUID modelId = UUID.randomUUID();

    @Mock private MessageRepository messages;
    @Mock private ModelVersionRepository models;
    @Mock private IntentPredictionRepository predictions;
    @Mock private PlatformTransactionManager manager;

    @ParameterizedTest
    @MethodSource("invalidAnalyses")
    void rejectsInvalidPredictionBeforeOpeningTransaction(MlAnalysis analysis, PredictionDecision decision,
                                                           PredictionPersistenceException.Kind kind) {
        assertFailure(() -> service().persist(messageId, analysis, decision), kind);
        verifyNoInteractions(manager, messages, models, predictions);
    }

    static Stream<Arguments> invalidAnalyses() {
        return Stream.of(
                Arguments.of(null, PredictionDecision.CLARIFY, INVALID_INPUT),
                Arguments.of(analysis(VERSION, STORED), null, INVALID_DECISION),
                Arguments.of(new MlAnalysis(null, STORED, VERSION, List.of()), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis(null, STORED), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis("\u0085\u00a0", STORED), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis("active", STORED), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis("v".repeat(41), STORED), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis("bad\u0000version", STORED), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis(VERSION, null), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis(VERSION, new BigDecimal("-0.000001")), PredictionDecision.CLARIFY, INVALID_PREDICTION),
                Arguments.of(analysis(VERSION, new BigDecimal("1.000001")), PredictionDecision.CLARIFY, INVALID_PREDICTION));
    }

    @ParameterizedTest
    @CsvSource({"0.125001,0.12500", "0.125005,0.12501", "0.99999999,1.00000", "1e-10000000,0.00000"})
    void roundsValidScoresWithoutRejectingSoftmaxPrecision(String input, String expected) {
        openTransaction();
        stubMessageAndModel();
        var score = new BigDecimal(expected);
        var row = persisted();
        row.setConfidence(score);
        when(predictions.insertIfAbsent(messageId, modelId, "FALLBACK", score, "CLARIFY")).thenReturn(1);
        when(predictions.findByMessageId(messageId)).thenReturn(Optional.of(row));
        assertThat(service().persist(messageId, analysis(VERSION, new BigDecimal(input)), PredictionDecision.CLARIFY).confidence())
                .isEqualTo(score);
    }

    @Test
    void missingMessageDoesNotReadRegistryOrWritePrediction() {
        var transaction = openTransaction();
        when(messages.findSenderTypeById(messageId)).thenReturn(Optional.empty());
        assertFailure(() -> service().persist(messageId, analysis(VERSION, STORED), PredictionDecision.CLARIFY), MESSAGE_NOT_FOUND);
        verify(manager).rollback(transaction);
        verifyNoInteractions(models, predictions);
    }

    @ParameterizedTest
    @EnumSource(value = SenderType.class, mode = EnumSource.Mode.EXCLUDE, names = "CUSTOMER")
    void rejectsNonCustomerSenders(SenderType sender) {
        openTransaction();
        when(messages.findSenderTypeById(messageId)).thenReturn(Optional.of(sender));
        assertFailure(() -> service().persist(messageId, analysis(VERSION, STORED), PredictionDecision.CLARIFY), INVALID_MESSAGE_SENDER);
        verifyNoInteractions(models, predictions);
    }

    @Test
    void unknownVersionNeverFallsBackToThereBeingAnActiveModel() {
        openTransaction();
        when(messages.findSenderTypeById(messageId)).thenReturn(Optional.of(SenderType.CUSTOMER));
        when(models.findIdByVersion(VERSION)).thenReturn(Optional.empty());
        assertFailure(() -> service().persist(messageId, analysis(VERSION, STORED), PredictionDecision.CLARIFY), UNKNOWN_MODEL_VERSION);
        verify(models).findIdByVersion(VERSION);
        verifyNoMoreInteractions(models);
        verifyNoInteractions(predictions);
    }

    @Test
    void persistsExactConfidenceAndExplicitDecisionInIndependentReadCommittedTransaction() {
        var transaction = openTransaction();
        stubMessageAndModel();
        when(predictions.insertIfAbsent(messageId, modelId, "FALLBACK", STORED, "CLARIFY")).thenReturn(1);
        when(predictions.findByMessageId(messageId)).thenReturn(Optional.of(persisted()));

        var result = service().persist(messageId, analysis(VERSION, new BigDecimal("0.12500000")), PredictionDecision.CLARIFY);

        assertThat(result.created()).isTrue();
        assertThat(result.modelVersionId()).isEqualTo(modelId);
        assertThat(result.intent()).isEqualTo(StoredPredictionIntent.FALLBACK);
        assertThat(result.decision()).isEqualTo(PredictionDecision.CLARIFY);
        var captured = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(manager).getTransaction(captured.capture());
        assertThat(captured.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThat(captured.getValue().getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        verify(manager).commit(transaction);
    }

    @Test
    void databaseErrorRollsBackWithoutReadingFromAbortedTransaction() {
        var transaction = openTransaction();
        stubMessageAndModel();
        when(predictions.insertIfAbsent(messageId, modelId, "FALLBACK", STORED, "CLARIFY"))
                .thenThrow(new DataIntegrityViolationException("private fixture detail"));

        assertFailure(() -> service().persist(messageId, analysis(VERSION, STORED), PredictionDecision.CLARIFY), DATABASE_FAILURE);

        verify(predictions).insertIfAbsent(messageId, modelId, "FALLBACK", STORED, "CLARIFY");
        verifyNoMoreInteractions(predictions);
        verify(manager).rollback(transaction);
    }

    @Test
    void classifiesCommitFailureBeforeCallerCanObserveSuccess() {
        var transaction = openTransaction();
        stubMessageAndModel();
        when(predictions.insertIfAbsent(messageId, modelId, "FALLBACK", STORED, "CLARIFY")).thenReturn(1);
        when(predictions.findByMessageId(messageId)).thenReturn(Optional.of(persisted()));
        doThrow(new TransactionSystemException("private fixture detail")).when(manager).commit(transaction);
        assertFailure(() -> service().persist(messageId, analysis(VERSION, STORED), PredictionDecision.CLARIFY), DATABASE_FAILURE);
    }

    @ParameterizedTest
    @CsvSource({"40001,true", "40P01,true", "55P03,true", "08006,false", "23505,false", "57014,false"})
    void retriesOnlyAllowlistedSqlStatesWithoutExposingTheCause(String sqlState, boolean retryable) {
        openTransaction();
        stubMessageAndModel();
        when(predictions.insertIfAbsent(messageId, modelId, "FALLBACK", STORED, "CLARIFY"))
                .thenThrow(new DataIntegrityViolationException("private fixture detail", new SQLException("private SQL", sqlState)));

        assertThatThrownBy(() -> service().persist(messageId, analysis(VERSION, STORED), PredictionDecision.CLARIFY))
                .isInstanceOfSatisfying(PredictionPersistenceException.class, failure -> {
                    assertThat(failure.kind()).isEqualTo(DATABASE_FAILURE);
                    assertThat(failure.retryable()).isEqualTo(retryable);
                    assertThat(failure.getCause()).isNull();
                    assertThat(failure).hasMessageNotContaining("private");
                });
    }

    private static MlAnalysis analysis(String version, BigDecimal confidence) {
        return new MlAnalysis(MlAnalysis.Intent.FALLBACK, confidence, version, List.of());
    }

    private void stubMessageAndModel() {
        when(messages.findSenderTypeById(messageId)).thenReturn(Optional.of(SenderType.CUSTOMER));
        when(models.findIdByVersion(VERSION)).thenReturn(Optional.of(modelId));
    }

    private SimpleTransactionStatus openTransaction() {
        var transaction = new SimpleTransactionStatus();
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(transaction);
        return transaction;
    }

    private IntentPrediction persisted() {
        var prediction = new IntentPrediction();
        prediction.setMessageId(messageId);
        prediction.setModelVersionId(modelId);
        prediction.setIntentCode(StoredPredictionIntent.FALLBACK);
        prediction.setConfidence(STORED);
        prediction.setDecision(PredictionDecision.CLARIFY);
        prediction.setCreatedAt(Instant.EPOCH);
        return prediction;
    }

    private PredictionPersistenceService service() {
        return new PredictionPersistenceService(messages, models, predictions, manager);
    }

    private static void assertFailure(Runnable command, PredictionPersistenceException.Kind kind) {
        assertThatThrownBy(command::run).isInstanceOfSatisfying(PredictionPersistenceException.class, failure -> {
            assertThat(failure.kind()).isEqualTo(kind);
            assertThat(failure).hasNoCause().hasMessageNotContaining("private fixture detail");
        });
    }
}
