package io.github.ltacode.aichatbot.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.ai.AiProcessingService.Outcome;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.handoff.HandoffEvent;
import io.github.ltacode.aichatbot.handoff.HandoffEventRepository;
import io.github.ltacode.aichatbot.message.BotMessageCommitted;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.message.CustomerMessageRequest;
import io.github.ltacode.aichatbot.message.CustomerMessageService;
import io.github.ltacode.aichatbot.message.Message;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.await;
import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.awaitOutcome;
import static io.github.ltacode.aichatbot.message.BotReplyPersistence.Outcome.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "chatbot.ai-processing.enabled=true", "chatbot.guest.ttl=PT2H",
        "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=validate"
}, classes = {AiChatbotApplication.class, BotReplyIT.Probes.class})
@ActiveProfiles("test")
class BotReplyIT {
    private static final boolean BE28 = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_be28_it".equals(System.getenv("DB_URL"));
    private static final String DB = BE28 ? "ai_chatbot_be28_it" : "ai_chatbot_be26_it";
    private static final String FIXTURE_PREFIX = BE28 ? "BE28_FIXTURE_" : "BE26_FIXTURE_";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String MODEL = "synthetic-be25";
    private static final String REPLY = "Phản hồi tổng hợp 📦";
    private static final String GREETING = "Xin chào! Tôi là trợ lý tư vấn sản phẩm và hỗ trợ khách hàng. Tôi có thể giúp gì cho bạn?";
    private static final String FAQ = "  Nội dung xác nhận phí giao hàng 📦.\n  ";
    static final AtomicReference<Consumer<UUID>> AFTER_LOCK = new AtomicReference<>();
    static final AtomicReference<Consumer<UUID>> AFTER_GUEST_LOCK = new AtomicReference<>();
    private static final AtomicReference<Consumer<UUID>> AFTER_PREDICTION = new AtomicReference<>();
    static final AtomicReference<Consumer<Message>> BEFORE_INSERT = new AtomicReference<>();
    static final AtomicReference<Consumer<BotMessageCommitted>> ON_EVENT = new AtomicReference<>();
    static final AtomicReference<Consumer<HandoffEvent>> BEFORE_AUDIT = new AtomicReference<>();
    static final AtomicReference<Runnable> AFTER_BOT_COMMIT = new AtomicReference<>();

    @Autowired private BotReplyPersistence replies;
    @Autowired private CustomerMessageService customers;
    @Autowired private AiProcessingService processing;
    @Autowired private GuestTokenService tokens;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @LocalServerPort private int port;
    @MockitoBean private MlHttpClient ml;
    private DriverManagerDataSource fixtureSource;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void protectTarget(DynamicPropertyRegistry registry) {
        assertThat(URL.equals(System.getenv("DB_URL"))
                && (DB + "_app").equals(System.getenv("DB_USERNAME"))
                && (DB + "_fixture").equals(System.getenv(FIXTURE_PREFIX + "USERNAME")))
                .as("Only exact BE-26 or BE-28 disposable target and scoped identities").isTrue();
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> DB + "_app");
    }

    @BeforeEach
    void verifyScope() {
        fixtureSource = new DriverManagerDataSource(URL, DB + "_fixture", System.getenv(FIXTURE_PREFIX + "PASSWORD"));
        fixture = new JdbcTemplate(fixtureSource);
        String identity = """
                SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                       host(inet_server_addr()) || ':' || inet_server_port()
                """;
        assertThat(runtime.queryForObject(identity, String.class)).isEqualTo(DB + "/" + DB + "_app/" + DB + "_app/127.0.0.1:5432");
        assertThat(fixture.queryForObject(identity, String.class))
                .isEqualTo(DB + "/" + DB + "_fixture/" + DB + "_fixture/127.0.0.1:5432");
        assertThat(fixture.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid)) > 0
                FROM pg_constraint WHERE conname='ck_intent_predictions_intent'
                  AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
        fixture.update("INSERT INTO public.model_versions(version) VALUES (?) ON CONFLICT DO NOTHING", MODEL);
    }

    @AfterEach
    void clearProbes() {
        AFTER_LOCK.set(null);
        AFTER_PREDICTION.set(null);
        BEFORE_INSERT.set(null);
        ON_EVENT.set(null);
    }

    @Test
    void committedBotHasCustomerTargetAndReplayAndConflictCreateNoRowOrEvent() {
        Guest guest = guest(1);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        AtomicInteger notified = new AtomicInteger();
        ON_EVENT.set(event -> {
            assertThat(event.conversationId()).isEqualTo(guest.id());
            assertThat(event.sequenceNo()).isEqualTo(2);
            assertThat(fixture.queryForMap("""
                    SELECT sender_type, replied_to_message_id, content, request_payload_hash, sender_staff_user_id
                    FROM public.messages WHERE id=? AND conversation_id=? AND sequence_no=?
                    """, event.messageId(), guest.id(), event.sequenceNo()))
                    .containsEntry("sender_type", "BOT").containsEntry("replied_to_message_id", target)
                    .containsEntry("content", REPLY).containsEntry("request_payload_hash", null)
                    .containsEntry("sender_staff_user_id", null);
            notified.incrementAndGet();
        });

        assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(CREATED);
        assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(ALREADY_EXISTS);
        assertThat(replies.persist(guest.id(), target, "Contested reply")).isEqualTo(CONFLICT);
        assertThat(notified).hasValue(1);
        assertState(guest, 2, 1);
        assertThat(fixture.queryForObject("SELECT content FROM public.messages WHERE conversation_id=? AND sender_type='BOT'",
                String.class, guest.id())).isEqualTo(REPLY);
        System.out.println("BE25 INSERT REPLAY PASS | committed-row event visibility | conflict retains original");
    }

    @ParameterizedTest
    @ValueSource(strings = {"WAITING_AGENT", "AGENT_ACTIVE", "CLOSED"})
    void nonBotStatesSuppressCreation(String state) {
        Guest guest = guest(1);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        fixture.update("UPDATE public.conversations SET status=?,assigned_staff_id=? WHERE id=?",
                state, state.equals("AGENT_ACTIVE") ? staff() : null, guest.id());
        AtomicInteger events = countEvents(guest);
        assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(STATE_SUPPRESSED);
        assertState(guest, 1, 0);
        assertThat(events).hasValue(0);
    }

    @Test
    void invalidTargetRejectsCrossConversationMissingNonCustomerAndUncommittedSource() throws Exception {
        Guest guest = guest(3);
        Guest other = guest(1);
        UUID outsider = fixtureMessage(other, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        var invalid = List.of(UUID.randomUUID(), outsider,
                fixtureMessage(guest, 1, "BOT", UUID.randomUUID(), null, null),
                fixtureMessage(guest, 2, "SYSTEM", UUID.randomUUID(), null, null),
                fixtureMessage(guest, 3, "STAFF", UUID.randomUUID(), null, staff()));
        AtomicInteger events = countEvents(guest);
        for (UUID target : invalid) {
            assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(INVALID_TARGET);
        }
        try (Connection transaction = fixtureSource.getConnection()) {
            transaction.setAutoCommit(false);
            UUID target = UUID.randomUUID();
            try (var insert = transaction.prepareStatement("""
                    INSERT INTO public.messages(id,conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                    VALUES (?,?,?,4,'CUSTOMER','Synthetic in-flight source',repeat('f',64))
                    """)) {
                insert.setObject(1, target);
                insert.setObject(2, guest.id());
                insert.setObject(3, UUID.randomUUID());
                assertThat(insert.executeUpdate()).isEqualTo(1);
                assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(INVALID_TARGET);
            } finally {
                transaction.rollback();
            }
        }
        assertState(guest, 3, 1);
        assertThat(events).hasValue(0);
    }

    @Test
    void deterministicKeyOwnedByAnotherSenderIsConflictAndInvalidContentIsRejected() {
        Guest guest = guest(2);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        UUID occupiedKey = UUID.nameUUIDFromBytes(("ai-chatbot:be25:bot-reply:" + target).getBytes(StandardCharsets.UTF_8));
        fixtureMessage(guest, 2, "CUSTOMER", occupiedKey, null, null);
        AtomicInteger events = countEvents(guest);
        assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(CONFLICT);
        assertThat(replies.persist(guest.id(), target, "📦".repeat(4001))).isEqualTo(INVALID_CONTENT);
        assertState(guest, 2, 0);
        assertThat(events).hasValue(0);
    }

    @Test
    void realInsertFailureRollsBackCounterAndDoesNotNotify() {
        Guest guest = guest(1);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        UUID staff = staff();
        AtomicInteger attempted = new AtomicInteger();
        AtomicInteger events = countEvents(guest);
        BEFORE_INSERT.set(message -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(sequence(runtime, guest)).isEqualTo(2);
            assertThat(sequence(fixture, guest)).isEqualTo(1);
            message.setSenderStaffUserId(staff);
            attempted.incrementAndGet();
        });
        assertThatThrownBy(() -> replies.persist(guest.id(), target, REPLY))
                .hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(error -> ((SQLException) error).getSQLState()).isEqualTo("23514");
        BEFORE_INSERT.set(null);
        assertThat(attempted).hasValue(1);
        assertState(guest, 1, 0);
        assertThat(sender(target)).isEqualTo("CUSTOMER");
        assertThat(events).hasValue(0);
        assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(CREATED);
        assertState(guest, 2, 1);
        assertThat(events).hasValue(1);
        System.out.println("BE25 ATOMIC ROLLBACK PASS | FK/attribution CHECK SQLSTATE 23514 | independent visibility | sequence 2 reused");
    }

    @Test
    void listenerFailureDoesNotChangeCommittedResult() {
        Guest guest = guest(1);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        ON_EVENT.set(event -> { throw new IllegalStateException("Synthetic event consumer failure"); });
        assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(CREATED);
        assertState(guest, 2, 1);
        assertThat(replies.persist(guest.id(), target, REPLY)).isEqualTo(ALREADY_EXISTS);
    }

    @Test
    void stateUpdateHoldingLockWinsAndBotReadsCommittedNewState() throws Exception {
        Guest guest = guest(1);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        UUID staff = staff();
        AtomicInteger events = countEvents(guest);
        try (Connection stateWriter = fixtureSource.getConnection(); var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            stateWriter.setAutoCommit(false);
            int blocker = pid(stateWriter);
            try {
                claim(stateWriter, guest, staff);
                var bot = executor.submit(() -> replies.persist(guest.id(), target, REPLY));
                waitForBlocker(blocker);
                stateWriter.commit();
                assertThat(bot.get(5, TimeUnit.SECONDS)).isEqualTo(STATE_SUPPRESSED);
            } finally {
                stateWriter.rollback();
            }
        }
        assertState(guest, 1, 0);
        assertThat(events).hasValue(0);
        System.out.println("BE25 RACE B PASS | state writer held lock | pg_blocking_pids proved BOT waited | BOT suppressed");
    }

    @Test
    void botHoldingLockCommitsBeforeStateUpdater() throws Exception {
        Guest guest = guest(2);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        UUID second = fixtureMessage(guest, 2, "CUSTOMER", UUID.randomUUID(), null, null);
        UUID staff = staff();
        var botLocked = new CountDownLatch(1);
        var releaseBot = new CountDownLatch(1);
        AtomicInteger blocker = new AtomicInteger();
        AtomicInteger events = countEvents(guest);
        AFTER_LOCK.set(id -> {
            if (id.equals(guest.id()) && botLocked.getCount() != 0) {
                blocker.set(runtime.queryForObject("SELECT pg_backend_pid()", Integer.class));
                botLocked.countDown();
                awaitThread(releaseBot);
            }
        });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var bot = executor.submit(() -> replies.persist(guest.id(), target, REPLY));
            try {
                await(botLocked);
                var state = executor.submit(() -> {
                    try (Connection connection = fixtureSource.getConnection()) {
                        connection.setAutoCommit(false);
                        claim(connection, guest, staff);
                        assertThat(sequence(new JdbcTemplate(new org.springframework.jdbc.datasource.SingleConnectionDataSource(connection, true)),
                                guest)).isEqualTo(3);
                        connection.commit();
                    }
                    return true;
                });
                waitForBlocker(blocker.get());
                releaseBot.countDown();
                assertThat(bot.get(5, TimeUnit.SECONDS)).isEqualTo(CREATED);
                assertThat(state.get(5, TimeUnit.SECONDS)).isTrue();
            } finally {
                releaseBot.countDown();
            }
        }
        assertThat(replies.persist(guest.id(), second, REPLY)).isEqualTo(STATE_SUPPRESSED);
        assertState(guest, 3, 1);
        assertThat(events).hasValue(1);
        System.out.println("BE25 RACE C PASS | claim simulation waited behind BOT | one BOT committed | later BOT suppressed");
    }

    @Test
    void concurrentDuplicateWorkersConsumeOneSequenceAndEvent() throws Exception {
        Guest guest = guest(1);
        UUID target = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        AtomicInteger events = countEvents(guest);
        var firstLocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var blocker = new AtomicInteger();
        AFTER_LOCK.set(id -> {
            if (id.equals(guest.id()) && firstLocked.getCount() != 0) {
                blocker.set(runtime.queryForObject("SELECT pg_backend_pid()", Integer.class));
                firstLocked.countDown();
                awaitThread(release);
            }
        });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> replies.persist(guest.id(), target, REPLY));
            try {
                await(firstLocked);
                var duplicate = executor.submit(() -> replies.persist(guest.id(), target, REPLY));
                waitForBlocker(blocker.get());
                release.countDown();
                assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(CREATED);
                assertThat(duplicate.get(5, TimeUnit.SECONDS)).isEqualTo(ALREADY_EXISTS);
            } finally {
                release.countDown();
            }
        }
        assertState(guest, 2, 1);
        assertThat(events).hasValue(1);
        System.out.println("BE25 RACE D PASS | independent duplicate workers | one row, sequence and notification");
    }

    @Test
    void customerAndBotWorkersShareSequenceAndOtherConversationProgresses() throws Exception {
        Guest guest = guest(2);
        UUID first = fixtureMessage(guest, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        UUID second = fixtureMessage(guest, 2, "CUSTOMER", UUID.randomUUID(), null, null);
        Guest other = guest(1);
        UUID otherTarget = fixtureMessage(other, 1, "CUSTOMER", UUID.randomUUID(), null, null);
        var firstLocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var blocker = new AtomicInteger();
        AFTER_LOCK.set(id -> {
            if (id.equals(guest.id()) && firstLocked.getCount() != 0) {
                blocker.set(runtime.queryForObject("SELECT pg_backend_pid()", Integer.class));
                firstLocked.countDown();
                awaitThread(release);
            }
        });
        when(ml.analyze("Synthetic concurrent CUSTOMER")).thenReturn(analysis(MlAnalysis.Intent.FALLBACK));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var bot = executor.submit(() -> replies.persist(guest.id(), first, REPLY));
            try {
                await(firstLocked);
                var customer = executor.submit(() -> customers.send(guest.id(), new GuestPrincipal(guest.session()),
                        new CustomerMessageRequest(UUID.randomUUID(), "Synthetic concurrent CUSTOMER")));
                waitForBlocker(blocker.get());
                assertThat(replies.persist(other.id(), otherTarget, REPLY)).isEqualTo(CREATED);
                release.countDown();
                assertThat(bot.get(5, TimeUnit.SECONDS)).isEqualTo(CREATED);
                var customerMessage = customer.get(5, TimeUnit.SECONDS).message();
                assertThat(customerMessage.sequenceNo()).isEqualTo("4");
                awaitOutcome(processing, customerMessage.messageId(), Outcome.CLARIFICATION_CREATED);
            } finally {
                release.countDown();
            }
        }
        assertThat(replies.persist(guest.id(), second, REPLY)).isEqualTo(CREATED);
        assertState(guest, 6, 3);
        assertState(other, 2, 1);
        assertThat(fixture.queryForList("SELECT sequence_no FROM public.messages WHERE conversation_id=? ORDER BY sequence_no",
                Long.class, guest.id())).containsExactly(1L, 2L, 3L, 4L, 5L, 6L);
        System.out.println("BE25 SHARED SEQUENCE PASS | CUSTOMER blocked behind BOT | independent conversation progressed");
    }

    @Test
    void workerCommitsPredictionBeforeBotAndReplaysDoNotDispatchOrRecurse() throws Exception {
        Guest guest = guestFromHttp();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        UUID key = UUID.randomUUID();
        AtomicReference<UUID> notified = new AtomicReference<>();
        ON_EVENT.set(event -> {
            assertThat(sender(event.messageId())).isEqualTo("BOT");
            notified.set(event.messageId());
        });
        BEFORE_INSERT.set(message -> assertThat(prediction(message.getRepliedToMessageId())).isEqualTo("AUTO_REPLY"));
        when(ml.analyze("Xin chào")).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            started.countDown();
            await(release);
            return analysis(MlAnalysis.Intent.GREETING);
        });
        UUID target;
        try {
            var response = post(guest, key, "Xin chào");
            assertThat(response.statusCode()).isEqualTo(201);
            target = id(response);
            await(started);
            assertState(guest, 1, 0);
            assertThat(post(guest, key, "Xin chào").statusCode()).isEqualTo(200);
        } finally {
            release.countDown();
        }
        awaitOutcome(processing, target, Outcome.BOT_CREATED);
        assertThat(notified.get()).isNotNull();
        assertThat(fixture.queryForMap("SELECT content,replied_to_message_id FROM public.messages WHERE id=?", notified.get()))
                .containsEntry("content", GREETING).containsEntry("replied_to_message_id", target);
        assertThat(post(guest, key, "Xin chào").statusCode()).isEqualTo(200);
        verify(ml, times(1)).analyze(anyString());
        assertState(guest, 2, 1);
        System.out.println("BE25 COMPOSITION PASS | HTTP ACK under delayed ML | prediction visible before BOT | no recursive ML");
    }

    @Test
    void realProductAndFaqReadsFeedApprovedLiteralsWithoutPlaceholderExpansion() throws Exception {
        fixture.update("""
                INSERT INTO public.products(sku,name,category,price,stock_qty,attributes_json)
                VALUES ('RT-PK-925','Chuột tổng hợp BE25','phu_kien',300000.25,NULL,'{}'::jsonb)
                """);
        fixture.update("""
                INSERT INTO public.faqs(intent_code,subtopic,question,answer_template)
                VALUES ('SHIPPING_POLICY','SHIPPING_FEE','FAQ tổng hợp',?)
                """, FAQ);
        Guest guest = guest(0);
        String question = "Giá RT-PK-925 bao nhiêu?";
        when(ml.analyze(question)).thenReturn(new MlAnalysis(MlAnalysis.Intent.PRODUCT_INFO,
                new BigDecimal("0.95000"), MODEL, List.of(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "RT-PK-925"))));
        when(ml.analyze("Phí giao hàng bao nhiêu?")).thenReturn(analysis(MlAnalysis.Intent.SHIPPING_INFO));
        UUID product = id(post(guest, UUID.randomUUID(), question));
        awaitOutcome(processing, product, Outcome.BOT_CREATED);
        UUID faq = id(post(guest, UUID.randomUUID(), "Phí giao hàng bao nhiêu?"));
        awaitOutcome(processing, faq, Outcome.BOT_CREATED);
        assertThat(replyContent(product)).contains("Chuột tổng hợp BE25", "300000.25 VND").doesNotContain("tồn", "còn hàng");
        assertThat(replyContent(faq)).isEqualTo(FAQ);
        assertState(guest, 4, 2);
    }

    @Test
    void lateStateTransitionAfterPredictionSuppressesBotInsert() throws Exception {
        Guest guest = guest(0);
        var committed = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        AFTER_PREDICTION.set(id -> {
            assertThat(prediction(id)).isEqualTo("AUTO_REPLY");
            committed.countDown();
            awaitThread(resume);
        });
        AtomicInteger events = countEvents(guest);
        when(ml.analyze("Xin chào")).thenReturn(analysis(MlAnalysis.Intent.GREETING));
        UUID target;
        try {
            target = id(post(guest, UUID.randomUUID(), "Xin chào"));
            await(committed);
            fixture.update("UPDATE public.conversations SET status='AGENT_ACTIVE',assigned_staff_id=? WHERE id=?",
                    staff(), guest.id());
        } finally {
            resume.countDown();
        }
        awaitOutcome(processing, target, Outcome.BOT_STATE_SUPPRESSED);
        assertState(guest, 1, 0);
        assertThat(events).hasValue(0);
        System.out.println("BE25 RACE A PASS | delayed AUTO_REPLY after committed prediction | valid state change committed first");
    }

    @Test
    void terminalPredictionFailureCannotDeliverAndBotInsertFailurePreservesPrediction() throws Exception {
        Guest unknown = guest(0);
        when(ml.analyze("Unknown model")).thenReturn(new MlAnalysis(MlAnalysis.Intent.GREETING, new BigDecimal("0.95000"),
                "unregistered-be25", List.of()));
        UUID invalidModel = id(post(unknown, UUID.randomUUID(), "Unknown model"));
        awaitOutcome(processing, invalidModel, Outcome.HANDOFF_COMMITTED);
        assertState(unknown, 1, 0);
        assertThat(predictionCount(invalidModel)).isZero();

        Guest guest = guest(0);
        UUID staff = staff();
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger events = countEvents(guest);
        BEFORE_INSERT.set(message -> {
            assertThat(prediction(message.getRepliedToMessageId())).isEqualTo("AUTO_REPLY");
            message.setSenderStaffUserId(staff);
            attempts.incrementAndGet();
        });
        when(ml.analyze("Xin chào")).thenReturn(analysis(MlAnalysis.Intent.GREETING));
        UUID target = id(post(guest, UUID.randomUUID(), "Xin chào"));
        awaitOutcome(processing, target, Outcome.HANDOFF_COMMITTED);
        assertThat(sender(target)).isEqualTo("CUSTOMER");
        assertThat(prediction(target)).isEqualTo("AUTO_REPLY");
        assertState(guest, 1, 0);
        assertThat(attempts).hasValue(1);
        assertThat(events).hasValue(0);
        verify(ml, times(1)).analyze("Xin chào");
        System.out.println("BE25 FAILURE BOUNDARIES PASS | failed prediction disables BOT | failed BOT preserves prediction");
    }

    @Test
    void validPostMlHandoffCommitsStateWithoutBotMessage() throws Exception {
        Guest guest = guest(0);
        when(ml.analyze("Tôi muốn gửi khiếu nại")).thenReturn(analysis(MlAnalysis.Intent.GREETING));
        UUID target = id(post(guest, UUID.randomUUID(), "Tôi muốn gửi khiếu nại"));
        awaitOutcome(processing, target, Outcome.HANDOFF_COMMITTED);
        assertThat(prediction(target)).isEqualTo("HANDOFF");
        assertThat(fixture.queryForObject("SELECT status FROM public.conversations WHERE id=?", String.class, guest.id()))
                .isEqualTo("WAITING_AGENT");
        assertState(guest, 1, 0);
    }

    private Guest guest(long sequence) {
        var token = tokens.issue();
        UUID session = fixture.queryForObject("""
                INSERT INTO public.customer_sessions(public_token_hash,expires_at) VALUES (?,?) RETURNING id
                """, UUID.class, token.tokenHash(), OffsetDateTime.ofInstant(token.expiresAt(), ZoneOffset.UTC));
        UUID id = fixture.queryForObject("""
                INSERT INTO public.conversations(customer_session_id,last_message_seq) VALUES (?,?) RETURNING id
                """, UUID.class, session, sequence);
        return new Guest(session, id, token.rawToken());
    }

    private Guest guestFromHttp() throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            var response = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/guest-sessions"))
                    .timeout(Duration.ofSeconds(5)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(201);
            var payload = json.readTree(response.body());
            UUID conversation = UUID.fromString(payload.path("conversationId").asText());
            UUID session = fixture.queryForObject("SELECT customer_session_id FROM public.conversations WHERE id=?",
                    UUID.class, conversation);
            return new Guest(session, conversation, payload.path("sessionToken").asText());
        }
    }

    private UUID staff() {
        return fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role) VALUES (?,'synthetic-invalid-credential','STAFF') RETURNING id
                """, UUID.class, UUID.randomUUID() + "@example.invalid");
    }

    private UUID fixtureMessage(Guest guest, int seq, String sender, UUID key, UUID target, UUID staff) {
        return fixture.queryForObject("""
                INSERT INTO public.messages(conversation_id,replied_to_message_id,client_message_id,sequence_no,
                    sender_type,sender_staff_user_id,content,request_payload_hash)
                VALUES (?,?,?,?,?,?,'Synthetic reply target',?) RETURNING id
                """, UUID.class, guest.id(), target, key, seq, sender, staff, sender.equals("CUSTOMER") ? "f".repeat(64) : null);
    }

    private static MlAnalysis analysis(MlAnalysis.Intent intent) {
        return new MlAnalysis(intent, new BigDecimal("0.95000"), MODEL, List.of());
    }

    private HttpResponse<String> post(Guest guest, UUID key, String content) throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                            + "/api/v1/conversations/" + guest.id() + "/messages"))
                    .timeout(Duration.ofSeconds(5)).header("Content-Type", "application/json")
                    .header("Authorization", "Guest " + guest.rawToken())
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("clientMessageId", key, "content", content))))
                    .build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private UUID id(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(json.readTree(response.body()).path("messageId").asText());
    }

    private static void claim(Connection connection, Guest guest, UUID staff) throws SQLException {
        try (var update = connection.prepareStatement(
                "UPDATE public.conversations SET status='AGENT_ACTIVE',assigned_staff_id=? WHERE id=?")) {
            update.setQueryTimeout(4);
            update.setObject(1, staff);
            update.setObject(2, guest.id());
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private static int pid(Connection connection) throws SQLException {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT pg_backend_pid()")) {
            assertThat(rows.next()).isTrue();
            return rows.getInt(1);
        }
    }

    private void waitForBlocker(int blocker) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(fixture.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid)))
                    """, Boolean.class, blocker))) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(15));
        }
        throw new AssertionError("PostgreSQL did not observe the expected lock wait");
    }

    private void assertState(Guest guest, long lastSequence, int botCount) {
        assertThat(sequence(fixture, guest)).isEqualTo(lastSequence);
        assertThat(fixture.queryForObject("SELECT count(*) FROM public.messages WHERE conversation_id=? AND sender_type='BOT'",
                Integer.class, guest.id())).isEqualTo(botCount);
    }

    private static long sequence(JdbcTemplate db, Guest guest) {
        return db.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?", Long.class, guest.id());
    }

    private String sender(UUID id) {
        return fixture.queryForObject("SELECT sender_type FROM public.messages WHERE id=?", String.class, id);
    }

    private String prediction(UUID id) {
        return fixture.queryForObject("SELECT decision FROM public.intent_predictions WHERE message_id=?", String.class, id);
    }

    private int predictionCount(UUID id) {
        return fixture.queryForObject("SELECT count(*) FROM public.intent_predictions WHERE message_id=?", Integer.class, id);
    }

    private String replyContent(UUID target) {
        return fixture.queryForObject("SELECT content FROM public.messages WHERE replied_to_message_id=?", String.class, target);
    }

    private static void awaitThread(CountDownLatch latch) {
        try {
            await(latch);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Probe interrupted", interrupted);
        }
    }

    private static AtomicInteger countEvents(Guest guest) {
        var events = new AtomicInteger();
        ON_EVENT.set(event -> {
            if (event.conversationId().equals(guest.id())) {
                events.incrementAndGet();
            }
        });
        return events;
    }

    private record Guest(UUID session, UUID id, String rawToken) {
        @Override
        public String toString() {
            return "Guest[conversationId=" + id + "]";
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Probes {
        @Bean
        static BeanPostProcessor observeRealDatabaseCalls() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof ConversationRepository) {
                        return observe(bean, false, invocation -> {
                            Object value = invocation.proceed();
                            Consumer<UUID> probe = switch (invocation.getMethod().getName()) {
                                case "lockForBotReply" -> AFTER_LOCK.get();
                                case "lockOwnedForSend" -> AFTER_GUEST_LOCK.get();
                                default -> null;
                            };
                            if (probe != null) {
                                probe.accept((UUID) invocation.getArguments()[0]);
                            }
                            return value;
                        });
                    }
                    if (bean instanceof MessageRepository) {
                        return observe(bean, false, invocation -> {
                            Consumer<Message> probe = BEFORE_INSERT.get();
                            if (probe != null && invocation.getMethod().getName().equals("saveAndFlush")
                                    && invocation.getArguments()[0] instanceof Message message) {
                                probe.accept(message);
                            }
                            return invocation.proceed();
                        });
                    }
                    if (bean instanceof PredictionPersistenceService) {
                        return observe(bean, true, invocation -> {
                            Object value = invocation.proceed();
                            Consumer<UUID> probe = AFTER_PREDICTION.get();
                            if (probe != null && invocation.getMethod().getName().equals("persist")) {
                                probe.accept((UUID) invocation.getArguments()[0]);
                            }
                            return value;
                        });
                    }
                    if (bean instanceof HandoffEventRepository) {
                        return observe(bean, false, invocation -> {
                            var probe = BEFORE_AUDIT.get();
                            if (probe != null && invocation.getMethod().getName().equals("saveAndFlush")) {
                                probe.accept((HandoffEvent) invocation.getArguments()[0]);
                            }
                            return invocation.proceed();
                        });
                    }
                    if (bean instanceof BotReplyPersistence) {
                        return observe(bean, true, invocation -> {
                            Object value = invocation.proceed();
                            var probe = AFTER_BOT_COMMIT.get();
                            if (probe != null && invocation.getMethod().getName().equals("persist")) {
                                probe.run();
                            }
                            return value;
                        });
                    }
                    return bean;
                }
            };
        }

        private static Object observe(Object target, boolean classProxy, MethodInterceptor interceptor) {
            var proxy = new ProxyFactory(target);
            proxy.setProxyTargetClass(classProxy);
            proxy.addAdvice(interceptor);
            return proxy.getProxy();
        }

        @Bean
        BotObserver botObserver() {
            return new BotObserver();
        }
    }

    static class BotObserver {
        @EventListener
        void afterBotCommit(BotMessageCommitted event) {
            Consumer<BotMessageCommitted> listener = ON_EVENT.get();
            if (listener != null) {
                listener.accept(event);
            }
        }
    }
}
