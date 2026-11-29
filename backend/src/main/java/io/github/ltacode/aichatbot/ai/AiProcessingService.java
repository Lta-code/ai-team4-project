package io.github.ltacode.aichatbot.ai;

import io.github.ltacode.aichatbot.ai.AiProcessingConfiguration.Settings;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.decision.DecisionResult;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.message.CustomerMessageCommitted;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.ml.MlIntegrationException;
import io.github.ltacode.aichatbot.prediction.IntentPredictionRepository;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceException;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceService;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

final class AiProcessingService implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AiProcessingService.class);
    private final MessageRepository messages;
    private final IntentPredictionRepository predictions;
    private final MlHttpClient ml;
    private final PredictionPersistenceService persistence;
    private final AiDecisionProvider decisions;
    private final Settings settings;
    private final BotReplyRenderer renderer;
    private final BotReplyPersistence botReplies;
    private final ThreadPoolExecutor workers;
    private final ScheduledThreadPoolExecutor retries;
    private final Object monitor = new Object();
    private final Map<UUID, Work> active = new HashMap<>();
    private final LinkedHashMap<UUID, Outcome> terminal = new LinkedHashMap<>();
    private boolean closed;

    AiProcessingService(MessageRepository messages, IntentPredictionRepository predictions, MlHttpClient ml,
                        PredictionPersistenceService persistence, AiDecisionProvider decisions, Settings settings,
                        BotReplyRenderer renderer, BotReplyPersistence botReplies) {
        this.messages = messages;
        this.predictions = predictions;
        this.ml = ml;
        this.persistence = persistence;
        this.decisions = decisions;
        this.settings = settings;
        this.renderer = renderer;
        this.botReplies = botReplies;
        workers = new ThreadPoolExecutor(settings.workers(), settings.workers(), 0, TimeUnit.NANOSECONDS,
                new ArrayBlockingQueue<>(settings.queueCapacity()), namedThreads("ai-worker-"),
                new ThreadPoolExecutor.AbortPolicy());
        retries = new ScheduledThreadPoolExecutor(1, namedThreads("ai-retry-"), new ThreadPoolExecutor.AbortPolicy());
        retries.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        if (decisions == null) {
            LOG.warn("AI processing inactive because there is no unique decision provider");
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(CustomerMessageCommitted event) {
        try {
            submit(event.messageId());
        } catch (RuntimeException failure) {
            LOG.warn("AI submission failed messageId={} outcome=SUBMISSION_FAILURE", event.messageId());
        }
    }

    void submit(UUID id) {
        if (decisions == null) {
            return;
        }
        synchronized (monitor) {
            if (active.containsKey(id) || terminal.containsKey(id)) {
                return;
            }
            Work work = new Work(id);
            if (closed) {
                record(work, Outcome.SHUTDOWN, "admission_closed");
            } else if (active.size() >= settings.workers() + settings.queueCapacity()) {
                record(work, Outcome.SATURATED, "active_limit");
            } else {
                active.put(id, work);
                enqueue(work);
            }
        }
    }

    // Called under monitor by initial submission and by the retry timer.
    private void enqueue(Work work) {
        if (active.get(work.id) != work) {
            return;
        }
        try {
            workers.execute(() -> run(work));
        } catch (RejectedExecutionException rejected) {
            finish(work, closed ? Outcome.SHUTDOWN : Outcome.SATURATED, "worker_rejected");
        } catch (RuntimeException failure) {
            finish(work, Outcome.FAILED, "worker_submission");
        }
    }

    private void run(Work work) {
        Stage stage = work.analysis == null ? Stage.INFERENCE : Stage.PERSISTENCE;
        try {
            if (!canStart(work)) {
                return;
            }
            if (work.analysis == null) {
                var content = messages.findBotActiveCustomerContent(work.id);
                if (content.isEmpty()) {
                    finish(work, Outcome.INELIGIBLE, "before_inference");
                    return;
                }
                if (predictions.existsByMessageId(work.id)) {
                    finish(work, Outcome.ALREADY_PERSISTED, "durable_guard");
                    return;
                }
                if (!startAttempt(work, stage)) {
                    return;
                }
                work.analysis = Objects.requireNonNull(ml.analyze(content.get()));
                if (!canStart(work)) {
                    return;
                }
                if (!eligibleForPersistence(work)) {
                    return;
                }
                work.decision = decisions.decide(content.get(), work.analysis);
                if (work.decision == null) {
                    finish(work, Outcome.FAILED, "missing_decision");
                    return;
                }
                stage = Stage.PERSISTENCE;
            }
            // The audit write and BOT delivery have separate commit boundaries.
            if (canStart(work) && eligibleForPersistence(work) && startAttempt(work, stage)) {
                persistence.persist(work.id, work.analysis, work.decision.decision());
                deliverAfterPrediction(work);
            }
        } catch (MlIntegrationException failure) {
            if (stage == Stage.INFERENCE && work.analysis == null && retryableMlFailure(failure)) {
                retry(work, stage, failure.kind().name());
            } else {
                finish(work, Outcome.FAILED, failure.kind().name());
            }
        } catch (PredictionPersistenceException failure) {
            if (stage == Stage.PERSISTENCE && failure.kind() == PredictionPersistenceException.Kind.DATABASE_FAILURE
                    && failure.retryable()) {
                retry(work, stage, failure.kind().name());
            } else {
                finish(work, Outcome.FAILED, failure.kind().name());
            }
        } catch (RuntimeException failure) {
            finish(work, Outcome.FAILED, "unexpected_stage_failure");
        }
    }

    private void deliverAfterPrediction(Work work) {
        switch (work.decision.decision()) {
            case CLARIFY -> finish(work, Outcome.CLARIFICATION_DEFERRED, "prediction_persisted");
            case HANDOFF -> finish(work, Outcome.HANDOFF_DEFERRED, "prediction_persisted");
            case AUTO_REPLY -> deliverBotReply(work);
        }
    }

    private void deliverBotReply(Work work) {
        try {
            if (!canStart(work)) {
                return;
            }
            if (work.analysis.intent() != work.decision.originalIntent()) {
                finish(work, Outcome.BOT_INVALID_EVIDENCE, "prediction_intent_mismatch");
                return;
            }
            var rendered = renderer.render(work.decision);
            if (rendered.status() != BotReplyRenderer.Status.RENDERED) {
                finish(work, rendered.status() == BotReplyRenderer.Status.INVALID_EVIDENCE
                        ? Outcome.BOT_INVALID_EVIDENCE : Outcome.BOT_INVALID_CONTENT, rendered.status().name());
                return;
            }
            var conversationId = messages.findCustomerConversationId(work.id);
            if (conversationId.isEmpty()) {
                finish(work, Outcome.BOT_INVALID_TARGET, "missing_customer_target");
                return;
            }
            if (!canStart(work)) {
                return;
            }
            var delivery = botReplies.persist(conversationId.get(), work.id, rendered.content());
            finish(work, switch (delivery) {
                case CREATED -> Outcome.BOT_CREATED;
                case ALREADY_EXISTS -> Outcome.BOT_ALREADY_EXISTS;
                case CONFLICT -> Outcome.BOT_CONFLICT;
                case STATE_SUPPRESSED -> Outcome.BOT_STATE_SUPPRESSED;
                case INVALID_TARGET -> Outcome.BOT_INVALID_TARGET;
                case INVALID_CONTENT -> Outcome.BOT_INVALID_CONTENT;
            }, delivery.name());
        } catch (RuntimeException failure) {
            finish(work, Outcome.BOT_DELIVERY_FAILED, "delivery_stage_failure");
        }
    }

    private boolean eligibleForPersistence(Work work) {
        if (messages.findBotActiveCustomerContent(work.id).isPresent()) {
            return true;
        }
        finish(work, Outcome.INELIGIBLE, "before_persistence");
        return false;
    }

    private static boolean retryableMlFailure(MlIntegrationException failure) {
        return switch (failure.kind()) {
            case CONNECTION_FAILURE, CONNECTION_TIMEOUT, RESPONSE_TIMEOUT -> true;
            case HTTP_SERVER_ERROR -> Integer.valueOf(502).equals(failure.httpStatus())
                    || Integer.valueOf(503).equals(failure.httpStatus())
                    || Integer.valueOf(504).equals(failure.httpStatus());
            default -> false;
        };
    }

    private boolean canStart(Work work) {
        synchronized (monitor) {
            if (active.get(work.id) != work) {
                return false;
            }
            if (Thread.currentThread().isInterrupted()) {
                finish(work, Outcome.FAILED, "interrupted");
                return false;
            }
            if (remainingNanos(work) <= 0) {
                finish(work, Outcome.BUDGET_EXHAUSTED, "admission_budget");
                return false;
            }
            return true;
        }
    }

    private boolean startAttempt(Work work, Stage stage) {
        synchronized (monitor) {
            if (!canStart(work)) {
                return false;
            }
            if (stage == Stage.INFERENCE) {
                work.inferenceAttempts++;
            } else {
                work.persistenceAttempts++;
            }
            return true;
        }
    }

    private void retry(Work work, Stage stage, String reason) {
        synchronized (monitor) {
            if (!canStart(work)) {
                return;
            }
            int attempts = stage == Stage.INFERENCE ? work.inferenceAttempts : work.persistenceAttempts;
            long delay = settings.retryBackoff().toNanos();
            if (attempts >= settings.maxAttempts()) {
                finish(work, Outcome.RETRY_EXHAUSTED, reason);
            } else if (remainingNanos(work) <= delay) {
                finish(work, Outcome.BUDGET_EXHAUSTED, reason);
            } else {
                try {
                    // One timer per active reservation. The active limit bounds the timer queue.
                    retries.schedule(() -> {
                        synchronized (monitor) {
                            enqueue(work);
                        }
                    }, delay, TimeUnit.NANOSECONDS);
                    LOG.info("AI processing messageId={} stage={} attempt={} outcome=RETRY_WAIT reason={}",
                            work.id, stage, attempts, reason);
                } catch (RejectedExecutionException rejected) {
                    finish(work, closed ? Outcome.SHUTDOWN : Outcome.SATURATED, "retry_rejected");
                } catch (RuntimeException failure) {
                    finish(work, Outcome.FAILED, "retry_submission");
                }
            }
        }
    }

    private long remainingNanos(Work work) {
        return settings.admissionBudget().toNanos() - (System.nanoTime() - work.started);
    }

    private void finish(Work work, Outcome outcome, String reason) {
        synchronized (monitor) {
            if (active.remove(work.id, work)) {
                record(work, outcome, reason);
            }
        }
    }

    private void record(Work work, Outcome outcome, String reason) {
        terminal.put(work.id, outcome);
        if (terminal.size() > settings.terminalCapacity()) {
            terminal.pollFirstEntry();
        }
        LOG.info("AI processing messageId={} outcome={} reason={} inferenceAttempts={} persistenceAttempts={} elapsedMs={}",
                work.id, outcome, reason, work.inferenceAttempts, work.persistenceAttempts,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - work.started));
    }

    Outcome outcome(UUID id) {
        synchronized (monitor) {
            return terminal.get(id);
        }
    }

    @Override
    public void close() {
        synchronized (monitor) {
            if (closed) {
                return;
            }
            closed = true;
            retries.shutdownNow();
            workers.shutdownNow();
            active.values().forEach(work -> record(work, Outcome.SHUTDOWN, "service_closed"));
            active.clear();
        }
        try {
            workers.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static ThreadFactory namedThreads(String prefix) {
        AtomicInteger number = new AtomicInteger();
        return task -> new Thread(task, prefix + number.incrementAndGet());
    }

    enum Outcome {
        CLARIFICATION_DEFERRED, HANDOFF_DEFERRED, ALREADY_PERSISTED, INELIGIBLE, FAILED, RETRY_EXHAUSTED,
        BUDGET_EXHAUSTED, SATURATED, SHUTDOWN, BOT_CREATED, BOT_ALREADY_EXISTS, BOT_CONFLICT,
        BOT_STATE_SUPPRESSED, BOT_INVALID_EVIDENCE, BOT_INVALID_TARGET, BOT_INVALID_CONTENT, BOT_DELIVERY_FAILED
    }
    private enum Stage { INFERENCE, PERSISTENCE }

    private static final class Work {
        private final UUID id;
        private final long started = System.nanoTime();
        private int inferenceAttempts;
        private int persistenceAttempts;
        private MlAnalysis analysis;
        private DecisionResult decision;

        private Work(UUID id) {
            this.id = id;
        }
    }
}
