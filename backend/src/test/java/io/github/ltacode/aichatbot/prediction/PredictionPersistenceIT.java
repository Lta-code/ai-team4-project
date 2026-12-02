package io.github.ltacode.aichatbot.prediction;

import io.github.ltacode.aichatbot.database.Be43PostgresTarget;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static io.github.ltacode.aichatbot.prediction.PredictionPersistenceException.Kind.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "logging.level.org.hibernate.SQL=DEBUG")
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PredictionPersistenceIT {
    private static final String DB = Be43PostgresTarget.database("ai_chatbot_be19_it");
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String ACTIVE_MODEL = "be19-active-fixture";
    private static final String PREDICTION_SQL = """
            INSERT INTO public.intent_predictions(message_id, model_version_id, intent_code, confidence, decision)
            VALUES (?,?,?,?,?) RETURNING id
            """;
    private static final String MESSAGE_SQL = """
            INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
            VALUES (?,?,?,?,'Synthetic fixture',?) RETURNING id
            """;
    private static final BigDecimal SCORE = new BigDecimal("0.91425");

    @Autowired private Environment environment;
    @Autowired private PredictionPersistenceService service;
    @Autowired private IntentPredictionRepository predictions;
    private JdbcTemplate fixture;
    private UUID activeId;

    @DynamicPropertySource
    static void be43Target(DynamicPropertyRegistry registry) {
        if (Be43PostgresTarget.enabled()) Be43PostgresTarget.register(registry);
    }

    @BeforeAll
    void verifyIsolatedDatabaseThenProvisionSyntheticActiveFixture() {
        assertThat(environment.getRequiredProperty("DB_URL")).isEqualTo(URL);
        assertThat(environment.getRequiredProperty("DB_USERNAME")).isEqualTo(APP);
        assertThat(environment.getRequiredProperty(Be43PostgresTarget.fixturePrefix("BE19_FIXTURE_") + "USERNAME")).isEqualTo(FIXTURE);
        var app = new JdbcTemplate(new DriverManagerDataSource(URL, APP, environment.getRequiredProperty("DB_PASSWORD")));
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE, environment.getRequiredProperty(Be43PostgresTarget.fixturePrefix("BE19_FIXTURE_") + "PASSWORD")));
        for (var identity : Map.of(APP, app, FIXTURE, fixture).entrySet()) {
            assertThat(identity.getValue().queryForObject("""
                    SELECT current_database()=? AND current_user=? AND current_user=session_user
                        AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=5432
                    """, Boolean.class, DB, identity.getKey())).isTrue();
        }
        assertThat(app.queryForObject("""
                SELECT has_column_privilege(current_user, 'public.intent_predictions', 'message_id', 'INSERT')
                   AND NOT has_table_privilege(current_user, 'public.intent_predictions', 'INSERT')
                   AND NOT has_any_column_privilege(current_user, 'public.model_versions', 'INSERT')
                   AND NOT has_any_column_privilege(current_user, 'public.messages', 'UPDATE')
                   AND NOT has_column_privilege(current_user, 'public.messages', 'content', 'SELECT')
                """, Boolean.class)).isTrue();
        if (Be43PostgresTarget.enabled()) Be43PostgresTarget.requireV2(app);
        assertThat(activeCount()).isZero();
        activeId = model(ACTIVE_MODEL, true);
        assertThat(activeCount()).isEqualTo(1);
    }

    @Test
    void persistsExactInactiveProvenanceAndPreservesLegacyAndCustomerState() {
        var customer = message("CUSTOMER");
        String original = snapshot(customer);
        String version = "😀".repeat(40);
        UUID registered = model(version, false);
        Instant before = Instant.now().minusSeconds(2);
        var analysis = new MlAnalysis(MlAnalysis.Intent.PRODUCT_COMPARISON, SCORE, version,
                List.of(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "Synthetic fixture")));
        var result = service.persist(customer.id(), analysis, PredictionDecision.CLARIFY);

        assertThat(result.created()).isTrue();
        assertThat(result.id()).isNotNull();
        assertThat(result.messageId()).isEqualTo(customer.id());
        assertThat(result.modelVersionId()).isEqualTo(registered).isNotEqualTo(activeId);
        assertThat(result.intent()).isEqualTo(StoredPredictionIntent.PRODUCT_COMPARISON);
        assertThat(result.confidence()).isEqualTo(SCORE);
        assertThat(result.decision()).isEqualTo(PredictionDecision.CLARIFY);
        assertThat(result.createdAt()).isBetween(before, Instant.now().plusSeconds(2));
        Map<String, Object> row = fixture.queryForMap("SELECT * FROM public.intent_predictions WHERE id=?", result.id());
        assertThat(row.get("message_id")).isEqualTo(customer.id());
        assertThat(row.get("model_version_id")).isEqualTo(registered);
        assertThat(row.get("intent_code")).isEqualTo("PRODUCT_COMPARISON");
        assertThat(row.get("confidence")).isEqualTo(SCORE);
        assertThat(row.get("decision")).isEqualTo("CLARIFY");
        assertThat(((Timestamp) row.get("created_at")).toInstant()).isEqualTo(result.createdAt());
        var historical = predictions.findByMessageId(UUID.fromString(environment.getRequiredProperty("BE19_LEGACY_MESSAGE"))).orElseThrow();
        assertThat(historical.getId().toString()).isEqualTo(environment.getRequiredProperty("BE19_LEGACY_PREDICTION"));
        assertThat(historical.getIntentCode()).isEqualTo(StoredPredictionIntent.PRODUCT_SEARCH);
        assertThat(snapshot(customer)).isEqualTo(original);
        assertThat(activeCount()).isEqualTo(1);
        System.out.println("BE19 DURABLE PASS | independent UUID and UTC readback | exact inactive model | legacy ID, CUSTOMER and conversation unchanged");
    }

    @ParameterizedTest
    @EnumSource(MlAnalysis.Intent.class)
    void storesEveryPhoBertLabelIncludingFallback(MlAnalysis.Intent intent) {
        var customer = message("CUSTOMER");
        BigDecimal score = intent == MlAnalysis.Intent.FALLBACK ? BigDecimal.ZERO : BigDecimal.ONE;
        var result = service.persist(customer.id(), new MlAnalysis(intent, score, ACTIVE_MODEL, List.of()), PredictionDecision.HANDOFF);
        assertThat(result.confidence()).isEqualByComparingTo(score);
        assertThat(result.intent().name()).isEqualTo(intent.name());
        assertThat(count(customer)).isEqualTo(1);
    }

    @Test
    void unknownWrongCaseAndNonCustomerDoNotWriteOrChangeRegistry() {
        var customer = message("CUSTOMER");
        var bot = message("BOT");
        var registrySize = fixture.queryForObject("SELECT count(*) FROM public.model_versions", Long.class);
        for (String version : List.of("unregistered-fixture", ACTIVE_MODEL.toUpperCase(java.util.Locale.ROOT))) {
            assertFailure(() -> service.persist(customer.id(), analysis(version, SCORE), PredictionDecision.CLARIFY), UNKNOWN_MODEL_VERSION);
        }
        assertFailure(() -> service.persist(bot.id(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY), INVALID_MESSAGE_SENDER);
        assertFailure(() -> service.persist(UUID.randomUUID(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY), MESSAGE_NOT_FOUND);
        assertThat(count(customer)).isZero();
        assertThat(count(bot)).isZero();
        assertThat(fixture.queryForObject("SELECT count(*) FROM public.model_versions", Long.class)).isEqualTo(registrySize);
        assertThat(activeCount()).isEqualTo(1);
    }

    @Test
    void storesQuantizedSoftmaxWithoutChangingOriginalScore() {
        var customer = message("CUSTOMER");
        var analysis = analysis(ACTIVE_MODEL, new BigDecimal("0.9975520968437195"));
        var result = service.persist(customer.id(), analysis, PredictionDecision.CLARIFY);
        assertThat(result.confidence()).isEqualByComparingTo("0.99755");
        assertThat(analysis.confidence()).isEqualByComparingTo("0.9975520968437195");
        assertThat(count(customer)).isEqualTo(1);
    }

    @Test
    void identicalRepeatReturnsOriginalRowAndAllSemanticDifferencesConflict() {
        var customer = message("CUSTOMER");
        var original = service.persist(customer.id(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY);
        var replay = service.persist(customer.id(), analysis(ACTIVE_MODEL, new BigDecimal("0.91425000")), PredictionDecision.CLARIFY);
        assertThat(replay.created()).isFalse();
        assertThat(replay.id()).isEqualTo(original.id());
        assertThat(replay.createdAt()).isEqualTo(original.createdAt());
        String other = "fixture-" + UUID.randomUUID().toString().substring(0, 8);
        model(other, false);
        var changed = List.of(analysis(other, SCORE), analysis(ACTIVE_MODEL, new BigDecimal("0.91426")),
                new MlAnalysis(MlAnalysis.Intent.COMPLAINT, SCORE, ACTIVE_MODEL, List.of()));
        for (MlAnalysis analysis : changed) {
            assertFailure(() -> service.persist(customer.id(), analysis, PredictionDecision.CLARIFY), CONFLICTING_PREDICTION);
        }
        assertFailure(() -> service.persist(customer.id(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.HANDOFF), CONFLICTING_PREDICTION);
        assertThat(count(customer)).isEqualTo(1);
        assertThat(predictions.findByMessageId(customer.id()).orElseThrow().getId()).isEqualTo(original.id());
        System.out.println("BE19 DUPLICATE PASS | numeric equality replay | differing model, intent, score and decision conflict");
    }

    @Test
    void twoApplicationTransactionsWithDifferentScoresDoNotOverwriteTheWinner() throws Exception {
        var customer = message("CUSTOMER");
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> race(customer, SCORE, ready, start));
            var second = executor.submit(() -> race(customer, new BigDecimal("0.91426"), ready, start));
            boolean started = ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            assertThat(started).isTrue();
            var results = List.of(first.get(8, TimeUnit.SECONDS), second.get(8, TimeUnit.SECONDS));
            assertThat(results.stream().flatMap(Optional::stream)).singleElement().satisfies(winner -> {
                assertThat(winner.created()).isTrue();
                var stored = predictions.findByMessageId(customer.id()).orElseThrow();
                assertThat(stored.getId()).isEqualTo(winner.id());
                assertThat(stored.getConfidence()).isEqualTo(winner.confidence());
            });
        }
        assertThat(count(customer)).isEqualTo(1);
        System.out.println("BE19 APP RACE PASS | two application transactions | one created, one conflict | winner unchanged");
    }

    private Optional<PredictionPersistenceService.Result> race(MessageFixture customer, BigDecimal score,
                                                               CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
        try {
            return Optional.of(service.persist(customer.id(), analysis(ACTIVE_MODEL, score), PredictionDecision.CLARIFY));
        } catch (PredictionPersistenceException conflict) {
            assertThat(conflict.kind()).isEqualTo(CONFLICTING_PREDICTION);
            return Optional.empty();
        }
    }

    @Test
    void uncommittedCustomerMessageIsNotAValidPredictionTarget() throws Exception {
        var committed = message("CUSTOMER");
        String before = snapshot(committed);
        try (var connection = fixture.getDataSource().getConnection();
             var insert = connection.prepareStatement(MESSAGE_SQL)) {
            connection.setAutoCommit(false);
            insert.setObject(1, committed.conversation());
            insert.setObject(2, UUID.randomUUID());
            insert.setLong(3, 2);
            insert.setString(4, "CUSTOMER");
            insert.setString(5, "a".repeat(64));
            try (var rows = insert.executeQuery()) {
                assertThat(rows.next()).isTrue();
                UUID id = rows.getObject(1, UUID.class);
                assertFailure(() -> service.persist(id, analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY), MESSAGE_NOT_FOUND);
            }
            connection.rollback();
        }
        assertThat(snapshot(committed)).isEqualTo(before);
        assertThat(count(committed)).isZero();
        System.out.println("BE19 COMMITTED MESSAGE PASS | uncommitted sender invisible to persistence transaction");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void waitingApplicationTransactionHandlesCommitOrRollbackOfCompetingInsert(boolean commit) throws Exception {
        var customer = message("CUSTOMER");
        String before = snapshot(customer);
        try (var executor = Executors.newFixedThreadPool(2); var holder = fixture.getDataSource().getConnection()) {
            holder.setAutoCommit(false);
            int pid = backendPid(holder);
            UUID first = insertUncommitted(holder, customer.id());
            var retry = executor.submit(() -> service.persist(customer.id(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY));
            awaitBlockedBy(pid);
            var independent = message("CUSTOMER");
            var unrelated = executor.submit(() -> service.persist(independent.id(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY));
            assertThat(unrelated.get(3, TimeUnit.SECONDS).created()).isTrue();
            assertThat(count(independent)).isEqualTo(1);
            if (commit) {
                holder.commit();
            } else {
                assertThatThrownBy(() -> insertUncommitted(holder, customer.id())).isInstanceOfSatisfying(
                        PSQLException.class, error -> assertThat(error.getServerErrorMessage().getConstraint())
                                .isEqualTo("intent_predictions_message_id_key"));
                holder.rollback();
            }
            var result = retry.get(5, TimeUnit.SECONDS);
            assertThat(result.created()).isEqualTo(!commit);
            assertThat(result.id().equals(first)).isEqualTo(commit);
            assertThat(count(customer)).isEqualTo(1);
        }
        assertThat(snapshot(customer)).isEqualTo(before);
        System.out.printf("BE19 CONCURRENCY PASS | first transaction %s | waiting retry %s | second message committed independently%n",
                commit ? "committed" : "rolled back", commit ? "replayed winner" : "created once");
    }

    @Test
    void applicationDatabaseTimeoutLeavesCommittedCustomerIntactAndAllowsRetry() throws Exception {
        var customer = message("CUSTOMER");
        String before = snapshot(customer);
        try (var executor = Executors.newSingleThreadExecutor(); var holder = fixture.getDataSource().getConnection()) {
            holder.setAutoCommit(false);
            int pid = backendPid(holder);
            insertUncommitted(holder, customer.id());
            var blocked = executor.submit(() -> service.persist(customer.id(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY));
            awaitBlockedBy(pid);
            assertThatThrownBy(() -> blocked.get(10, TimeUnit.SECONDS))
                    .isInstanceOfSatisfying(ExecutionException.class, error -> {
                        assertThat(error.getCause()).isInstanceOfSatisfying(PredictionPersistenceException.class, failure -> {
                            assertThat(failure.kind()).isEqualTo(DATABASE_FAILURE);
                            assertThat(failure).hasNoCause();
                        });
                    });
            holder.rollback();
        }
        assertThat(count(customer)).isZero();
        assertThat(snapshot(customer)).isEqualTo(before);
        assertThat(service.persist(customer.id(), analysis(ACTIVE_MODEL, SCORE), PredictionDecision.CLARIFY).created()).isTrue();
        assertThat(count(customer)).isEqualTo(1);
        System.out.println("BE19 APP ROLLBACK PASS | real SQL timeout and rollback | committed CUSTOMER unchanged | retry created once");
    }

    @Test
    void postgresqlEnforcesActiveUniqueForeignKeysAndPredictionChecks() {
        var customer = message("CUSTOMER");
        String before = snapshot(customer);
        assertConstraint(() -> model("be19-second-active-fixture", true), "23505", "uq_model_versions_single_active");
        assertConstraint(() -> rawPrediction(UUID.randomUUID(), activeId, "FALLBACK", SCORE, "CLARIFY"),
                "23503", "intent_predictions_message_id_fkey");
        assertConstraint(() -> rawPrediction(customer.id(), UUID.randomUUID(), "FALLBACK", SCORE, "CLARIFY"),
                "23503", "intent_predictions_model_version_id_fkey");
        assertConstraint(() -> rawPrediction(customer.id(), activeId, "UNSUPPORTED", SCORE, "CLARIFY"),
                "23514", "ck_intent_predictions_intent");
        assertConstraint(() -> rawPrediction(customer.id(), activeId, "FALLBACK", new BigDecimal("1.10"), "CLARIFY"),
                "23514", "ck_intent_predictions_confidence");
        assertConstraint(() -> rawPrediction(customer.id(), activeId, "FALLBACK", SCORE, "PENDING"),
                "23514", "ck_intent_predictions_decision");
        assertThat(count(customer)).isZero();
        assertThat(activeCount()).isEqualTo(1);
        assertThat(snapshot(customer)).isEqualTo(before);
        System.out.println("BE19 CONSTRAINTS PASS | zero and one active supported | second active, both FKs and three CHECKs enforced | committed CUSTOMER intact");
    }

    private UUID insertUncommitted(Connection connection, UUID messageId) throws SQLException {
        try (var insert = connection.prepareStatement(PREDICTION_SQL)) {
            insert.setObject(1, messageId);
            insert.setObject(2, activeId);
            insert.setString(3, "FALLBACK");
            insert.setBigDecimal(4, SCORE);
            insert.setString(5, "CLARIFY");
            try (var rows = insert.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getObject(1, UUID.class);
            }
        }
    }

    private int backendPid(Connection connection) throws SQLException {
        try (var query = connection.createStatement(); var rows = query.executeQuery("SELECT pg_backend_pid()")) {
            assertThat(rows.next()).isTrue();
            return rows.getInt(1);
        }
    }

    private void awaitBlockedBy(int pid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(fixture.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                      WHERE datname=current_database() AND usename=? AND ?=ANY(pg_blocking_pids(pid)))
                    """, Boolean.class, APP, pid))) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        throw new AssertionError("Application did not reach the prediction unique-index lock");
    }

    private MessageFixture message(String sender) {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        UUID session = fixture.queryForObject("""
                INSERT INTO public.customer_sessions(public_token_hash,expires_at)
                VALUES (?,CURRENT_TIMESTAMP + interval '2 hours') RETURNING id
                """, UUID.class, hash);
        UUID conversation = fixture.queryForObject("""
                INSERT INTO public.conversations(customer_session_id,last_message_seq) VALUES (?,1) RETURNING id
                """, UUID.class, session);
        UUID id = fixture.queryForObject(MESSAGE_SQL, UUID.class, conversation, UUID.randomUUID(), 1L, sender,
                sender.equals("CUSTOMER") ? "a".repeat(64) : null);
        return new MessageFixture(id, conversation);
    }

    private UUID model(String version, boolean active) {
        return fixture.queryForObject("INSERT INTO public.model_versions(version,active) VALUES (?,?) RETURNING id",
                UUID.class, version, active);
    }

    private long activeCount() {
        return fixture.queryForObject("SELECT count(*) FROM public.model_versions WHERE active", Long.class);
    }

    private long count(MessageFixture message) {
        return fixture.queryForObject("SELECT count(*) FROM public.intent_predictions WHERE message_id=?", Long.class, message.id());
    }

    private String snapshot(MessageFixture message) {
        return fixture.queryForObject("""
                SELECT to_jsonb(c)::text || to_jsonb(m)::text
                FROM public.conversations c JOIN public.messages m ON m.conversation_id=c.id WHERE m.id=?
                """, String.class, message.id());
    }

    private UUID rawPrediction(UUID messageId, UUID modelId, String intent, BigDecimal score, String decision) {
        return fixture.queryForObject(PREDICTION_SQL, UUID.class, messageId, modelId, intent, score, decision);
    }

    private static MlAnalysis analysis(String version, BigDecimal score) {
        return new MlAnalysis(MlAnalysis.Intent.FALLBACK, score, version, List.of());
    }

    private static void assertFailure(Runnable call, PredictionPersistenceException.Kind kind) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(PredictionPersistenceException.class,
                error -> assertThat(error.kind()).isEqualTo(kind));
    }

    private static void assertConstraint(Runnable call, String state, String name) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DataIntegrityViolationException.class, failure -> {
            var postgres = (PSQLException) failure.getMostSpecificCause();
            assertThat(postgres.getSQLState()).isEqualTo(state);
            assertThat(postgres.getServerErrorMessage().getConstraint()).isEqualTo(name);
        });
    }

    private record MessageFixture(UUID id, UUID conversation) { }
}
