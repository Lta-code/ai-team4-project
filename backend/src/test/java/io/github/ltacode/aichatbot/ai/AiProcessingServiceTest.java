package io.github.ltacode.aichatbot.ai;

import io.github.ltacode.aichatbot.ai.AiProcessingConfiguration.Settings;
import io.github.ltacode.aichatbot.ai.AiProcessingService.Outcome;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.decision.DecisionResult;
import io.github.ltacode.aichatbot.handoff.InternalHandoffService;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.ml.MlIntegrationException;
import io.github.ltacode.aichatbot.prediction.IntentPredictionRepository;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceException;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AiProcessingServiceTest {
    static final String TEXT = "Synthetic BE20 query";
    static final MlAnalysis FALLBACK = new MlAnalysis(MlAnalysis.Intent.FALLBACK, new BigDecimal("0.62500"),
            "synthetic-be20", List.of());
    private static final DecisionResult FIXTURE_DECISION = new DecisionResult(PredictionDecision.CLARIFY,
            DecisionResult.ReasonCode.MODEL_FALLBACK, FALLBACK.intent(), null);
    private static final Settings SETTINGS = new Settings(2, 16, 128, 2, Duration.ofMillis(100), Duration.ofSeconds(10));

    private final MessageRepository messages = mock(MessageRepository.class);
    private final IntentPredictionRepository predictions = mock(IntentPredictionRepository.class);
    private final MlHttpClient ml = mock(MlHttpClient.class);
    private final AiDecisionProvider decisions = mock(AiDecisionProvider.class);
    private final PredictionPersistenceService persistence = mock(PredictionPersistenceService.class);
    private final BotReplyRenderer renderer = new BotReplyRenderer();
    private final InternalHandoffService handoffs = mock(InternalHandoffService.class);
    private final UUID replyConversation = UUID.randomUUID();
    private final BotReplyPersistence botReplies = mock(BotReplyPersistence.class);

    @Test
    void disabledByDefaultAndMissingProviderNeverRunsInferenceWhenFlagIsSet() {
        var context = new ApplicationContextRunner()
                .withInitializer(ctx -> {
                    ctx.getEnvironment().setActiveProfiles("test");
                    ctx.getBeanFactory().registerSingleton("predictionPersistence", persistence);
                    ctx.getBeanFactory().registerSingleton("botReplyPersistence", botReplies);
                    ctx.getBeanFactory().registerSingleton("internalHandoffService", handoffs);
                })
                .withUserConfiguration(AiProcessingConfiguration.class)
                .withBean(MessageRepository.class, () -> messages)
                .withBean(IntentPredictionRepository.class, () -> predictions)
                .withBean(MlHttpClient.class, () -> ml);
        context.run(ctx -> assertThat(ctx).doesNotHaveBean(AiProcessingService.class));
        context.withPropertyValues("chatbot.ai-processing.enabled=true").run(ctx -> {
            assertThat(ctx).hasSingleBean(AiProcessingService.class).doesNotHaveBean(AiDecisionProvider.class);
            assertThat(ctx.getBean(Settings.class)).isEqualTo(SETTINGS);
            ctx.getBean(AiProcessingService.class).submit(UUID.randomUUID());
            verifyNoInteractions(messages, predictions, persistence);
            verify(ml, times(0)).analyze(anyString());
        });
    }

    @Test
    void configurationBindsLowerLimitsAndRejectsExcessCapacity() {
        var context = new ApplicationContextRunner().withUserConfiguration(BoundSettings.class);
        context.withPropertyValues("chatbot.ai-processing.workers=1", "chatbot.ai-processing.queue-capacity=2",
                        "chatbot.ai-processing.terminal-capacity=3", "chatbot.ai-processing.max-attempts=1",
                        "chatbot.ai-processing.retry-backoff=50ms", "chatbot.ai-processing.admission-budget=1s")
                .run(ctx -> assertThat(ctx.getBean(Settings.class))
                        .isEqualTo(new Settings(1, 2, 3, 1, Duration.ofMillis(50), Duration.ofSeconds(1))));
        context.withPropertyValues("chatbot.ai-processing.queue-capacity=17")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void distinctMessagesUseTwoWorkersWhileConcurrentDuplicateAndSaturationDoNotConsumeAnotherReservation() throws Exception {
        var bothStarted = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        when(messages.findBotActiveCustomerContent(any())).thenReturn(Optional.of(TEXT));
        stubDelivery();
        when(decisions.decide(any(), any())).thenReturn(FIXTURE_DECISION);
        when(ml.analyze(TEXT)).thenAnswer(call -> {
            assertThat(Thread.currentThread().getName()).startsWith("ai-worker-");
            bothStarted.countDown();
            await(release);
            return FALLBACK;
        });
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var queued = UUID.randomUUID();
        var rejected = UUID.randomUUID();
        try (var processor = service(new Settings(2, 1, 4, 2, Duration.ofMillis(100), Duration.ofSeconds(10)));
             var callers = Executors.newFixedThreadPool(2)) {
            try {
                processor.submit(first);
                processor.submit(second);
                await(bothStarted);
                var callerStart = new CountDownLatch(1);
                var duplicate = callers.submit(() -> { await(callerStart); processor.submit(first); return null; });
                var fresh = callers.submit(() -> { await(callerStart); processor.submit(queued); return null; });
                callerStart.countDown();
                duplicate.get(5, TimeUnit.SECONDS);
                fresh.get(5, TimeUnit.SECONDS);
                processor.submit(rejected);
                assertThat(processor.outcome(rejected)).isEqualTo(Outcome.SATURATED);
                verify(ml, times(2)).analyze(TEXT);
            } finally {
                release.countDown();
            }
            awaitOutcome(processor, first, Outcome.CLARIFICATION_CREATED);
            awaitOutcome(processor, second, Outcome.CLARIFICATION_CREATED);
            awaitOutcome(processor, queued, Outcome.CLARIFICATION_CREATED);
            verify(ml, times(3)).analyze(TEXT);
            verifyNoInteractionsForRejected(rejected);
        }
    }

    @Test
    void retryUsesCachedAnalysisAndDecisionAndCountsEachStageIndependently() {
        UUID id = ready();
        var worker = new AtomicReference<AiProcessingService>();
        var firstInference = new AtomicLong();
        var firstPersist = new AtomicLong();
        long backoffNanos = SETTINGS.retryBackoff().toNanos();
        when(ml.analyze(TEXT)).thenAnswer(call -> {
            firstInference.set(System.nanoTime());
            throw mlFailure(MlIntegrationException.Kind.HTTP_SERVER_ERROR, 503);
        }).thenAnswer(call -> {
            assertThat(System.nanoTime() - firstInference.get()).isGreaterThanOrEqualTo(backoffNanos);
            return FALLBACK;
        });
        var lockFailure = persistenceFailure(PredictionPersistenceException.Kind.DATABASE_FAILURE, true);
        when(persistence.persist(id, FALLBACK, PredictionDecision.CLARIFY)).thenAnswer(call -> {
            assertSameJobDecision(worker.get(), id);
            firstPersist.set(System.nanoTime());
            throw lockFailure;
        }).thenAnswer(call -> {
            assertThat(System.nanoTime() - firstPersist.get()).isGreaterThanOrEqualTo(backoffNanos);
            assertThat(call.getArgument(1, MlAnalysis.class)).isSameAs(FALLBACK);
            assertSameJobDecision(worker.get(), id);
            return null;
        });
        try (var processor = service(SETTINGS)) {
            worker.set(processor);
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.CLARIFICATION_CREATED);
            processor.submit(id);
            verify(ml, times(2)).analyze(TEXT);
            verify(decisions).decide(TEXT, FALLBACK);
            verify(persistence, times(2)).persist(id, FALLBACK, PredictionDecision.CLARIFY);
        }
    }

    @Test
    void retryReusesAutoReplyEvidenceAndDeliveryFailureDoesNotRetryEitherStage() {
        UUID id = ready();
        UUID conversation = UUID.randomUUID();
        var analysis = new MlAnalysis(MlAnalysis.Intent.GREETING, new BigDecimal("0.90000"), "synthetic-be25", List.of());
        String greeting = "Xin chào bạn! ATELIER 4 có thể giúp bạn tìm sản phẩm thời trang hoặc hỗ trợ mua sắm ạ.";
        var decision = new DecisionResult(PredictionDecision.AUTO_REPLY, DecisionResult.ReasonCode.APPROVED_GREETING,
                analysis.intent(), new DecisionResult.GreetingEvidence(greeting));
        when(ml.analyze(TEXT)).thenReturn(analysis);
        when(decisions.decide(TEXT, analysis)).thenReturn(decision);
        var lockFailure = persistenceFailure(PredictionPersistenceException.Kind.DATABASE_FAILURE, true);
        when(persistence.persist(id, analysis, PredictionDecision.AUTO_REPLY))
                .thenThrow(lockFailure).thenReturn(null);
        when(messages.findCustomerConversationId(id)).thenReturn(Optional.of(conversation));
        when(botReplies.persist(org.mockito.ArgumentMatchers.eq(conversation), org.mockito.ArgumentMatchers.eq(id), org.mockito.ArgumentMatchers.eq(greeting), any())).thenThrow(new IllegalStateException("Synthetic BOT failure"));

        try (var processor = service(SETTINGS)) {
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.BOT_COMMIT_UNKNOWN);
            verify(ml).analyze(TEXT);
            verify(decisions).decide(TEXT, analysis);
            verify(persistence, times(2)).persist(id, analysis, PredictionDecision.AUTO_REPLY);
            verify(botReplies).persist(org.mockito.ArgumentMatchers.eq(conversation), org.mockito.ArgumentMatchers.eq(id),
                    org.mockito.ArgumentMatchers.eq(greeting), any(io.github.ltacode.aichatbot.message.BotResponseMetadata.class));
            verifyNoInteractions(handoffs);
        }
    }

    @Test
    void explicitHumanRequestHandsOffBeforeInferenceWithoutPredictionOrBotReply() {
        UUID id = UUID.fromString("00000001-1111-4111-8111-000000000001");
        when(messages.findBotActiveCustomerContent(id)).thenReturn(Optional.of("Cho tôi gặp nhân viên."));
        when(messages.findCustomerConversationId(id)).thenReturn(Optional.of(replyConversation));
        when(handoffs.request(replyConversation, id, "PRE_ML_HUMAN_SUPPORT_REQUESTED"))
                .thenReturn(InternalHandoffService.Outcome.COMMITTED);

        try (var processor = service(SETTINGS)) {
            processor.submit(id);

            awaitOutcome(processor, id, Outcome.HANDOFF_COMMITTED);
            verify(handoffs).request(replyConversation, id, "PRE_ML_HUMAN_SUPPORT_REQUESTED");
            verifyNoInteractions(ml, decisions, persistence, botReplies);
        }
    }

    @Test
    void stateChangeAfterInferenceSuppressesDecisionAndPrediction() {
        UUID id = UUID.randomUUID();
        when(messages.findBotActiveCustomerContent(id)).thenReturn(Optional.of(TEXT), Optional.empty());
        when(ml.analyze(TEXT)).thenReturn(FALLBACK);
        try (var processor = service(SETTINGS)) {
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.INELIGIBLE);
            verify(ml).analyze(TEXT);
            verifyNoInteractions(decisions, persistence);
        }
    }

    @Test
    void stateChangeDuringDecisionSuppressesPredictionAudit() {
        UUID id = ready();
        when(messages.findBotActiveCustomerContent(id))
                .thenReturn(Optional.of(TEXT), Optional.of(TEXT), Optional.empty());
        when(ml.analyze(TEXT)).thenReturn(FALLBACK);
        try (var processor = service(SETTINGS)) {
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.INELIGIBLE);
            verify(decisions).decide(TEXT, FALLBACK);
            verifyNoInteractions(persistence);
        }
    }

    @ParameterizedTest
    @CsvSource({"CONNECTION_FAILURE,,2", "CONNECTION_TIMEOUT,,2", "RESPONSE_TIMEOUT,,2",
            "HTTP_SERVER_ERROR,502,2", "HTTP_SERVER_ERROR,503,2", "HTTP_SERVER_ERROR,504,2",
            "HTTP_SERVER_ERROR,500,1", "HTTP_CLIENT_ERROR,429,1", "INVALID_CONFIGURATION,,1",
            "MALFORMED_JSON,,1", "INVALID_PREDICTION,,1", "INTERRUPTED,,1"})
    void retryExhaustionAndPermanentMlFailuresNeverInventPredictions(MlIntegrationException.Kind category,
                                                                     Integer status, int attempts) {
        UUID id = UUID.randomUUID();
        when(messages.findBotActiveCustomerContent(id)).thenReturn(Optional.of(TEXT));
        stubDelivery();
        var failure = mlFailure(category, status);
        when(ml.analyze(TEXT)).thenThrow(failure);
        try (var processor = service(SETTINGS)) {
            processor.submit(id);
            boolean localFailure = category == MlIntegrationException.Kind.INVALID_CONFIGURATION
                    || category == MlIntegrationException.Kind.INTERRUPTED;
            awaitOutcome(processor, id, localFailure ? Outcome.FAILED : Outcome.HANDOFF_COMMITTED);
            verify(handoffs, times(localFailure ? 0 : 1)).request(any(), any(), anyString());
            verify(ml, times(attempts)).analyze(TEXT);
            verifyNoInteractions(decisions, persistence);
        }
    }

    @ParameterizedTest
    @CsvSource({"UNKNOWN_MODEL_VERSION,false", "CONFLICTING_PREDICTION,false", "CONFIDENCE_PRECISION,false",
            "DATABASE_FAILURE,false", "DATABASE_FAILURE,true"})
    void persistenceExhaustionOrPermanentFailureNeverRepeatsInference(PredictionPersistenceException.Kind kind, boolean retry) {
        UUID id = ready();
        when(ml.analyze(TEXT)).thenReturn(FALLBACK);
        var failure = persistenceFailure(kind, retry);
        when(persistence.persist(id, FALLBACK, PredictionDecision.CLARIFY)).thenThrow(failure);
        try (var processor = service(SETTINGS)) {
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.HANDOFF_COMMITTED);
            verify(handoffs).request(replyConversation, id, "PREDICTION_" + kind.name());
            verify(ml).analyze(TEXT);
            verify(decisions).decide(TEXT, FALLBACK);
            verify(persistence, times(retry ? 2 : 1)).persist(id, FALLBACK, PredictionDecision.CLARIFY);
        }
    }

    @Test
    void retryReservationSuppressesDuplicatesAndShutdownCancelsThePendingRetry() {
        UUID failing = UUID.randomUUID();
        UUID sentinel = UUID.randomUUID();
        when(messages.findBotActiveCustomerContent(failing)).thenReturn(Optional.of(TEXT));
        var failure = mlFailure(MlIntegrationException.Kind.RESPONSE_TIMEOUT, null);
        when(ml.analyze(TEXT)).thenThrow(failure);
        try (var processor = service(new Settings(1, 3, 5, 2, Duration.ofSeconds(3), Duration.ofSeconds(10)))) {
            processor.submit(failing);
            processor.submit(sentinel);
            awaitOutcome(processor, sentinel, Outcome.INELIGIBLE);
            processor.submit(failing);
            var secondSentinel = UUID.randomUUID();
            processor.submit(secondSentinel);
            awaitOutcome(processor, secondSentinel, Outcome.INELIGIBLE);
            processor.close();
            assertThat(processor.outcome(failing)).isEqualTo(Outcome.SHUTDOWN);
            var afterShutdown = UUID.randomUUID();
            processor.submit(afterShutdown);
            assertThat(processor.outcome(afterShutdown)).isEqualTo(Outcome.SHUTDOWN);
            verify(ml).analyze(TEXT);
            verifyNoInteractions(decisions, persistence);
        }
    }

    @Test
    void budgetEndsBeforeRetryWhenBackoffCannotFit() {
        UUID id = UUID.randomUUID();
        when(messages.findBotActiveCustomerContent(id)).thenReturn(Optional.of(TEXT));
        when(ml.analyze(TEXT)).thenAnswer(call -> {
            long start = System.nanoTime();
            while (System.nanoTime() - start < Duration.ofMillis(500).toNanos()) {
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(2));
            }
            throw mlFailure(MlIntegrationException.Kind.RESPONSE_TIMEOUT, null);
        });
        try (var processor = service(new Settings(1, 1, 1, 2, Duration.ofMillis(750), Duration.ofSeconds(1)))) {
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.BUDGET_EXHAUSTED);
            verify(ml).analyze(TEXT);
            verifyNoInteractions(decisions, persistence);
        }
    }

    @Test
    void evictionOfTerminalEntryDoesNotBypassDurableCompletion() {
        UUID id = ready();
        when(ml.analyze(TEXT)).thenReturn(FALLBACK);
        try (var processor = service(new Settings(1, 2, 1, 2, Duration.ofMillis(100), Duration.ofSeconds(10)))) {
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.CLARIFICATION_CREATED);
            var other = UUID.randomUUID();
            processor.submit(other);
            awaitOutcome(processor, other, Outcome.INELIGIBLE);
            assertThat(processor.outcome(id)).isNull();
            when(predictions.existsByMessageId(id)).thenReturn(true);
            processor.submit(id);
            awaitOutcome(processor, id, Outcome.ALREADY_PERSISTED);
            verify(ml).analyze(TEXT);
        }
    }

    private void verifyNoInteractionsForRejected(UUID rejected) {
        verify(messages, times(0)).findBotActiveCustomerContent(rejected);
        verify(persistence, times(0)).persist(org.mockito.ArgumentMatchers.eq(rejected), any(), any());
    }

    private UUID ready() {
        UUID id = UUID.randomUUID();
        when(messages.findBotActiveCustomerContent(id)).thenReturn(Optional.of(TEXT));
        when(decisions.decide(TEXT, FALLBACK)).thenReturn(FIXTURE_DECISION);
        stubDelivery();
        return id;
    }

    private void stubDelivery() {
        when(messages.findCustomerConversationId(any())).thenReturn(Optional.of(replyConversation));
        when(botReplies.persist(any(), any(), anyString(), any())).thenReturn(BotReplyPersistence.Outcome.CREATED);
        when(handoffs.request(any(), any(), anyString())).thenReturn(InternalHandoffService.Outcome.COMMITTED);
    }

    static void await(CountDownLatch latch) throws InterruptedException {
        assertThat(latch.await(8, TimeUnit.SECONDS)).isTrue();
    }

    static void awaitOutcome(AiProcessingService processor, UUID id, Outcome expected) {
        long start = System.nanoTime();
        while (processor.outcome(id) == null && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(8)) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
        }
        assertThat(processor.outcome(id)).isEqualTo(expected);
    }

    private AiProcessingService service(Settings settings) {
        return new AiProcessingService(messages, predictions, ml, persistence, decisions, settings, renderer, botReplies, handoffs);
    }

    private static void assertSameJobDecision(AiProcessingService worker, UUID id) {
        var active = (Map<?, ?>) ReflectionTestUtils.getField(worker, "active");
        assertThat(ReflectionTestUtils.getField(active.get(id), "decision")).isSameAs(FIXTURE_DECISION);
    }

    private static MlIntegrationException mlFailure(MlIntegrationException.Kind kind, Integer status) {
        var failure = mock(MlIntegrationException.class);
        when(failure.kind()).thenReturn(kind);
        when(failure.httpStatus()).thenReturn(status);
        return failure;
    }

    private static PredictionPersistenceException persistenceFailure(PredictionPersistenceException.Kind kind, boolean retry) {
        var failure = mock(PredictionPersistenceException.class);
        when(failure.kind()).thenReturn(kind);
        when(failure.retryable()).thenReturn(retry);
        return failure;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(Settings.class)
    static class BoundSettings { }
}
