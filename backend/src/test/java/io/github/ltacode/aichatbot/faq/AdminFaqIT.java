package io.github.ltacode.aichatbot.faq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.faq.FaqMatchResult.Outcome;
import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.decision.DecisionResult;
import io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import java.math.BigDecimal;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import io.github.ltacode.aichatbot.staff.StaffAccountLock;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static io.github.ltacode.aichatbot.faq.AdminFaqController.PATH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H"
})
@ActiveProfiles({"test", "be34-it"})
@Import(AdminFaqIT.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AdminFaqIT {
    private static final String DB = "ai_chatbot_be34_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final Set<String> FAQ_FIELDS = Set.of("id", "intentCode", "subtopic", "question", "answerTemplate",
            "isActive", "updatedAt");
    private static final String FEE = "Phí ship bao nhiêu?";
    private static final String TIME = "Bao lâu thì nhận được hàng?";
    private static final String LITERAL = "  Mẫu kiểm thử FAQ.\nDòng thứ hai.  ";
    private static final Argon2PasswordEncoder PASSWORD_ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private FaqMatchingService matcher;
    @Autowired private AiDecisionProvider decisions;
    @Autowired private GuestTokenService guestTokens;
    @Autowired private ScenarioClock clock;
    @MockitoSpyBean private AdminFaqRepository faqs;
    @MockitoSpyBean private StaffAccountLock accounts;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .version(HttpClient.Version.HTTP_1_1).build();
    private DriverManagerDataSource fixtureConnection;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void guardTarget(DynamicPropertyRegistry registry) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE34_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use the exact approved BE-33 disposable identities");
        }
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
    }

    @BeforeAll
    void verifyTargetAndFixture() {
        fixtureConnection = new DriverManagerDataSource(URL, FIXTURE,
                Objects.requireNonNull(System.getenv("BE34_FIXTURE_PASSWORD"), "Fixture credential required"));
        fixture = new JdbcTemplate(fixtureConnection);
        assertIdentity(runtime, APP);
        assertIdentity(fixture, FIXTURE);
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.faqs", Integer.class)).isZero();
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.staff_users", Integer.class)).isZero();
        assertThat(runtime.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0 FROM pg_constraint
                WHERE conname='ck_intent_predictions_intent' AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
    }


    @Test
    void matcherAndRendererObserveCommittedEditsAndActivation() throws Exception {
        String admin = login(account("ADMIN")).bearer();
        var created = create(admin, "SHIPPING_POLICY", "\u00a0shipping_fee\u3000", FEE, LITERAL, null);
        var id = id(created);
        assertThat(keys(created)).isEqualTo(FAQ_FIELDS);
        assertThat(created.path("subtopic").asText()).isEqualTo("SHIPPING_FEE");
        assertThat(created.path("answerTemplate").asText()).isEqualTo(LITERAL);
        assertThat(created.path("isActive").booleanValue()).isTrue();
        assertThat(match(FEE).evidence().id()).isEqualTo(id);
        assertThat(render(FEE, Intent.SHIPPING_INFO)).isEqualTo(LITERAL);

        var edited = patch(admin, id, "{\"answerTemplate\":\"Mẫu đã cập nhật.\"}");
        assertThat(timestamp(edited)).isAfter(timestamp(created));
        assertThat(edited.path("question").asText()).isEqualTo(FEE);
        assertThat(render(FEE, Intent.SHIPPING_INFO)).isEqualTo("Mẫu đã cập nhật.");
        assertThat(patch(admin, id, "{\"answerTemplate\":\"Mẫu đã cập nhật.\"}")).isEqualTo(edited);
        var baseline = read(id);
        error(send("PATCH", PATH + "/" + id, admin, "{\"question\":\"Do not save\",\"answerTemplate\":\"{{price}}\"}"),
                400, "VALIDATION_ERROR");
        error(send("PATCH", PATH + "/" + UUID.randomUUID(), admin, "{\"question\":\"missing\"}"), 404, "NOT_FOUND");
        assertThat(read(id)).isEqualTo(baseline);

        var inactive = patch(admin, id, "{\"isActive\":false}");
        assertThat(read(id).path("is_active").booleanValue()).isFalse();
        assertThat(match(FEE).outcome()).isEqualTo(Outcome.FAQ_NOT_AVAILABLE);
        assertThat(decide(FEE, Intent.SHIPPING_INFO).decision()).isEqualTo(PredictionDecision.HANDOFF);
        assertThat(id(patch(admin, id, "{\"isActive\":true}"))).isEqualTo(id);
        assertThat(timestamp(inactive)).isAfter(timestamp(edited));
        assertThat(render(FEE, Intent.SHIPPING_INFO)).isEqualTo("Mẫu đã cập nhật.");

        create(admin, "RETURN_POLICY", "return_conditions", "Điều kiện đổi trả?", "Mẫu đổi trả.", null);
        assertThat(render("Điều kiện đổi trả?", Intent.RETURN_REFUND)).isEqualTo("Mẫu đổi trả.");
        create(admin, "SHIPPING_POLICY", "DEMO_UNMAPPED", "Bao lâu thì nhận được hàng?", "Mẫu ngoài routing.", null);
        assertThat(match(TIME).outcome()).isEqualTo(Outcome.FAQ_NOT_AVAILABLE);
        assertThat(decide(TIME, Intent.SHIPPING_INFO).reasonCode()).isEqualTo(ReasonCode.FAQ_NOT_AVAILABLE);
        assertThat(match("phí và thời gian giao hàng").outcome()).isEqualTo(Outcome.MULTIPLE_TOPICS);
        assertThat(matcher.match("phí ship", Intent.PRODUCT_INFO).outcome()).isEqualTo(Outcome.UNSUPPORTED_INTENT);
        fixture.update("""
                INSERT INTO public.faqs(intent_code,subtopic,question,answer_template,is_active)
                VALUES ('SHIPPING_POLICY','SHIPPING_SCHEDULE','Synthetic legacy','{{missing}}',true)
                """);
        assertThat(match("chọn giờ giao hàng").outcome()).isEqualTo(Outcome.UNUSABLE_TEMPLATE);
        assertThat(decide("chọn giờ giao hàng", Intent.SHIPPING_INFO).decision()).isEqualTo(PredictionDecision.HANDOFF);
        System.out.println("BE34 MATCHER PASS | after-commit edit/deactivate/reactivate | fee/time isolated | return and literal renderer | unsupported and unsafe fail closed");
    }

    @Test
    void listShowsInactiveAndUsesLiteralUnicodeSearchAndStablePaging() throws Exception {
        String admin = login(account("ADMIN")).bearer();
        fixture.update("""
                INSERT INTO public.faqs(intent_code,subtopic,question,answer_template,is_active)
                VALUES ('OTHER','PAGE_ALPHA',?,'fixture',true), ('OTHER','PAGE_BETA',?,'fixture',false)
                """, "ĐIỆN THOẠI %_ Page", "Điện thoại %_ Page Beta");
        var order = runtime.queryForList("""
                SELECT subtopic FROM public.faqs WHERE subtopic IN ('PAGE_ALPHA','PAGE_BETA') ORDER BY updated_at,id
                """, String.class);
        assertThat(runtime.queryForObject("""
                SELECT count(DISTINCT updated_at) FROM public.faqs WHERE subtopic IN ('PAGE_ALPHA','PAGE_BETA')
                """, Integer.class)).isOne();
        String query = PATH + "?intentCode=OTHER&q=" + encode("\u00a0điện thoại %_");
        var list = page(query, admin);
        assertThat(keys(list)).isEqualTo(Set.of("faqs", "page", "pageSize", "hasMore"));
        assertThat(list.path("pageSize").intValue()).isEqualTo(50);
        assertThat(items(list)).extracting(n -> n.path("subtopic").asText()).containsExactlyElementsOf(order);
        assertThat(items(list)).allSatisfy(n -> assertThat(keys(n)).isEqualTo(FAQ_FIELDS));
        var first = page(query + "&pageSize=1", admin);
        var next = page(query + "&page=1&pageSize=1", admin);
        assertThat(first.path("hasMore").booleanValue()).isTrue();
        assertThat(next.path("hasMore").booleanValue()).isFalse();
        assertThat(items(first).getFirst().path("subtopic").asText()).isEqualTo(order.getFirst());
        assertThat(items(next).getFirst().path("subtopic").asText()).isEqualTo(order.getLast());
        assertThat(items(page(query + "&page=999&pageSize=100", admin))).isEmpty();
        assertThat(items(page(query + "&subtopic=page_beta&isActive=false", admin))).hasSize(1);
        assertThat(items(page(query + "&isActive=true", admin))).hasSize(1);
        assertThat(items(page(PATH + "?q=" + encode("' OR 1=1 --"), admin))).isEmpty();
        System.out.println("BE34 LIST PASS | both states, exact fields, Unicode and literal search, filters, UUID tie-break and page cap");
    }

    @Test
    void activeAdminOnlyAndSessionLifecycle() throws Exception {
        var admin = account("ADMIN");
        String staff = login(account("STAFF")).bearer();
        String guest = "Guest " + guestTokens.issue().rawToken();
        String payload = createBody("OTHER", "AUTH_ABSENT", "Auth fixture?", "Static.", true);
        for (String credential : new String[]{null, guest, "Bearer invalid", staff}) {
            int status = staff.equals(credential) ? 403 : 401;
            String code = status == 403 ? "FORBIDDEN" : "UNAUTHENTICATED";
            error(send("GET", PATH, credential, null), status, code);
            error(send("POST", PATH, credential, payload), status, code);
            error(send("PATCH", PATH + "/" + UUID.randomUUID(), credential, "{\"isActive\":false}"), status, code);
        }
        var expired = login(admin);
        clock.now = expired.expiresAt();
        error(send("POST", PATH, expired.bearer(), payload), 401, "UNAUTHENTICATED");
        String revocable = login(admin).bearer();
        assertThat(send("POST", "/api/v1/auth/logout", revocable, null).statusCode()).isEqualTo(200);
        error(send("POST", PATH, revocable, payload), 401, "UNAUTHENTICATED");
        String current = login(admin).bearer();
        changeAccount(admin.id(), "STAFF", true);
        error(send("POST", PATH, current, payload), 403, "FORBIDDEN");
        changeAccount(admin.id(), "ADMIN", false);
        error(send("POST", PATH, current, payload), 401, "UNAUTHENTICATED");
        assertThat(activeCount("AUTH_ABSENT")).isZero();
        System.out.println("BE34 AUTH PASS | login and STAFF/Guest/Anonymous denial, expired and revoked, fresh role/active");
    }

    @Test
    void activePairConflictDoesNotOverwriteAndInactiveHistoryIsAllowed() throws Exception {
        String admin = login(account("ADMIN")).bearer();
        var active = id(create(admin, "OTHER", "PAIR_CONFLICT", "Active FAQ?", "Static.", null));
        var inactive = id(create(admin, "OTHER", "pair_conflict", "Inactive FAQ?", "Static.", false));
        create(admin, "OTHER", "pair_conflict", "Inactive history?", "Static.", false);
        var other = id(create(admin, "HUMAN_SUPPORT", "PAIR_CONFLICT", "Other intent?", "Static.", null));
        error(send("POST", PATH, admin, createBody("OTHER", " pair_conflict ", "Duplicate?", "Static.", null)),
                409, "FAQ_ACTIVE_CONFLICT");
        var baseline = read(inactive);
        error(send("PATCH", PATH + "/" + inactive, admin, "{\"isActive\":true,\"question\":\"No partial change\"}"),
                409, "FAQ_ACTIVE_CONFLICT");
        assertThat(read(inactive)).isEqualTo(baseline);
        var beforeKey = read(other);
        error(send("PATCH", PATH + "/" + other, admin, "{\"intentCode\":\"OTHER\",\"question\":\"No partial change\"}"),
                409, "FAQ_ACTIVE_CONFLICT");
        assertThat(read(other)).isEqualTo(beforeKey);
        patch(admin, active, "{\"isActive\":false}");
        assertThat(patch(admin, inactive, "{\"isActive\":true}").path("isActive").booleanValue()).isTrue();
        assertThat(patch(admin, other, "{\"subtopic\":\"move_ok\",\"intentCode\":\"PRODUCT_SEARCH\"}")
                .path("subtopic").asText()).isEqualTo("MOVE_OK");
        System.out.println("BE34 UNIQUENESS PASS | inactive duplicates allowed | create, key edit and reactivate conflicts are exact and atomic");
    }

    @Test
    void concurrentCreateWithSameActivePairHasOneWinner() throws Exception {
        String admin = login(account("ADMIN")).bearer();
        var reached = new CountDownLatch(2);
        doAnswer(call -> {
            reached.countDown();
            await(reached);
            return call.callRealMethod();
        }).when(faqs).insert(argThat(fields -> fields.subtopic().equals("RACE_CREATE")));
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var one = workers.submit(() -> send("POST", PATH, admin,
                    createBody("PRODUCT_INFO", "race_create", "Concurrent a?", "Static.", true)));
            var two = workers.submit(() -> send("POST", PATH, admin,
                    createBody("PRODUCT_INFO", "RACE_CREATE", "Concurrent b?", "Static.", true)));
            var a = one.get(10, TimeUnit.SECONDS);
            var b = two.get(10, TimeUnit.SECONDS);
            assertThat(List.of(a.statusCode(), b.statusCode())).containsExactlyInAnyOrder(201, 409);
            error(a.statusCode() == 409 ? a : b, 409, "FAQ_ACTIVE_CONFLICT");
        }
        assertThat(activeCount("RACE_CREATE")).isOne();
        System.out.println("BE34 CREATE RACE PASS | overlapping requests | 201 and 409 | one active pair");
    }

    @Test
    void concurrentDisjointPatchKeepsBothFields() throws Exception {
        String admin = login(account("ADMIN")).bearer();
        var id = id(create(admin, "OTHER", "RACE_PATCH", "Concurrent?", "Initial.", true));
        var firstLocked = new CountDownLatch(1);
        var bothAtLock = new CountDownLatch(2);
        doAnswer(call -> {
            bothAtLock.countDown();
            return call.callRealMethod();
        }).when(faqs).lock(id);
        var count = new AtomicInteger();
        doAnswer(call -> {
            if (count.getAndIncrement() == 0) {
                firstLocked.countDown();
                await(bothAtLock);
            }
            return call.callRealMethod();
        }).when(faqs).update(eq(id), any());
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(() -> patch(admin, id, "{\"question\":\"Changed question?\"}"));
            await(firstLocked);
            var second = workers.submit(() -> patch(admin, id, "{\"answerTemplate\":\"Changed answer.\"}"));
            assertThat(timestamp(second.get(10, TimeUnit.SECONDS))).isAfter(timestamp(first.get(10, TimeUnit.SECONDS)));
        }
        assertThat(read(id).path("question").asText()).isEqualTo("Changed question?");
        assertThat(read(id).path("answer_template").asText()).isEqualTo("Changed answer.");
        System.out.println("BE34 PATCH RACE PASS | disjoint fields on one locked row preserved");
    }

    @Test
    void postgresFailureRollsBackPatchAndDoesNotMapOtherUniqueErrorsTo409() throws Exception {
        String admin = login(account("ADMIN")).bearer();
        var id = id(create(admin, "OTHER", "ROLLBACK", "Initial?", "Initial.", true));
        var before = read(id);
        doAnswer(call -> {
            call.callRealMethod();
            try {
                runtime.update("UPDATE public.faqs SET answer_template=' ' WHERE id=?", id);
                throw new AssertionError("Expected constraint failure");
            } catch (DataIntegrityViolationException failure) {
                assertThat(((SQLException) failure.getMostSpecificCause()).getSQLState()).isEqualTo("23514");
                throw failure;
            }
        }).when(faqs).update(eq(id), any());
        var response = send("PATCH", PATH + "/" + id, admin, "{\"question\":\"Must roll back?\"}");
        error(response, 500, "INTERNAL_ERROR");
        assertThat(response.body()).doesNotContain("23514", "ck_faqs_content");
        assertThat(read(id)).isEqualTo(before);

        // An unrelated unique violation must stay 500. The runtime cannot control FAQ IDs.
        doAnswer(call -> {
            throw new DataIntegrityViolationException("synthetic unique violation", new SQLException("different rule", "23505"));
        }).when(faqs).insert(argThat(fields -> fields.subtopic().equals("UNRELATED_KEY")));
        error(send("POST", PATH, admin, createBody("OTHER", "UNRELATED_KEY", "Different?", "Static.", true)),
                500, "INTERNAL_ERROR");
        System.out.println("BE34 ROLLBACK PASS | actual SQLSTATE 23514 after UPDATE | committed row restored | unrelated 23505 stays 500");
    }

    @ParameterizedTest
    @CsvSource({"STAFF,true,403,FORBIDDEN", "ADMIN,false,401,UNAUTHENTICATED"})
    void currentAccountIsLockedBeforeFaqInBothRaceOrders(String newRole, boolean active, int status, String code)
            throws Exception {
        var losing = account("ADMIN");
        var winning = account("ADMIN");
        String losingToken = login(losing).bearer();
        String winningToken = login(winning).bearer();
        String topic = active ? "ROLE_RACE" : "INACTIVE_RACE";
        var id = id(create(winningToken, "OTHER", topic, "Account race baseline?", "Static.", true));
        var before = read(id);
        var atAccount = new CountDownLatch(1);
        doAnswer(call -> {
            atAccount.countDown();
            return call.callRealMethod();
        }).when(accounts).lockAdmin(losing.id());
        try (Connection change = fixtureConnection.getConnection(); var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            change.setAutoCommit(false);
            changeAccount(change, losing.id(), newRole, active);
            var request = tasks.submit(() -> send("PATCH", PATH + "/" + id, losingToken, "{\"question\":\"Must not persist?\"}"));
            try {
                await(atAccount);
                assertThat(request.isDone()).isFalse();
            } finally {
                change.commit();
            }
            error(request.get(10, TimeUnit.SECONDS), status, code);
        }
        assertThat(read(id)).isEqualTo(before);

        var faqLocked = new CountDownLatch(1);
        var releaseFaq = new CountDownLatch(1);
        doAnswer(call -> {
            var result = call.callRealMethod();
            faqLocked.countDown();
            await(releaseFaq);
            return result;
        }).when(faqs).lock(id);
        try (Connection change = fixtureConnection.getConnection(); var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            int pid;
            try (var statement = change.createStatement(); var result = statement.executeQuery("SELECT pg_backend_pid()")) {
                assertThat(result.next()).isTrue();
                pid = result.getInt(1);
            }
            var request = tasks.submit(() -> patch(winningToken, id, "{\"question\":\"Winner?\"}"));
            try {
                await(faqLocked);
                var changed = tasks.submit(() -> changeAccount(change, winning.id(), newRole, active));
                try {
                    awaitBlocked(pid);
                } finally {
                    releaseFaq.countDown();
                }
                assertThat(request.get(10, TimeUnit.SECONDS).path("question").asText()).isEqualTo("Winner?");
                assertThat(changed.get(10, TimeUnit.SECONDS)).isOne();
            } finally {
                releaseFaq.countDown();
            }
        }
        assertThat(read(id).path("question").asText()).isEqualTo("Winner?");
        error(send("PATCH", PATH + "/" + id, winningToken, "{\"question\":\"Denied?\"}"), status, code);
        System.out.println("BE34 ACCOUNT RACE PASS | " + code + " | account-first denies, write-first holds account until commit");
    }

    @Test
    void chunkedActualByteLimit() throws Exception {
        String auth = login(account("ADMIN")).bearer();
        String body = createBody("OTHER", "CHUNK_LIMIT", "Chunked FAQ?", "Static.", true);
        for (int limit : new int[]{32768, 32769}) {
            byte[] actual = (body + " ".repeat(limit - body.length())).getBytes(StandardCharsets.UTF_8);
            var publisher = HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(actual));
            assertThat(publisher.contentLength()).isEqualTo(-1);
            var response = sendPublisher("POST", PATH, auth, publisher);
            if (limit == 32768) {
                assertThat(response.statusCode()).isEqualTo(201);
            } else {
                error(response, 400, "VALIDATION_ERROR");
            }
        }
        assertThat(activeCount("CHUNK_LIMIT")).isOne();
        System.out.println("BE34 BYTE LIMIT PASS | chunked 32768 -> 201, 32769 -> 400");
    }

    private void awaitBlocked(int pid) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        do {
            if (Boolean.TRUE.equals(runtime.queryForObject("SELECT cardinality(pg_blocking_pids(?)) > 0", Boolean.class, pid))) {
                return;
            }
            Thread.sleep(20);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Account UPDATE did not wait on the held account lock");
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        assertThat(latch.await(3, TimeUnit.SECONDS)).as("deterministic concurrency rendezvous").isTrue();
    }

    private Account account(String role) {
        String email = "be34-" + UUID.randomUUID() + "@example.invalid";
        String pass = UUID.randomUUID().toString();
        var id = fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role,is_active) VALUES (?,?,?,true) RETURNING id
                """, UUID.class, email, PASSWORD_ENCODER.encode(pass), role);
        return new Account(id, email, pass);
    }

    private void changeAccount(UUID id, String role, boolean active) {
        assertThat(fixture.update("UPDATE public.staff_users SET role=?,is_active=? WHERE id=?", role, active, id)).isOne();
    }

    private static int changeAccount(Connection conn, UUID id, String role, boolean active) throws SQLException {
        try (var statement = conn.prepareStatement("UPDATE public.staff_users SET role=?,is_active=? WHERE id=?")) {
            statement.setString(1, role);
            statement.setBoolean(2, active);
            statement.setObject(3, id);
            return statement.executeUpdate();
        }
    }

    private Session login(Account account) throws Exception {
        String data = json.createObjectNode().put("email", account.email()).put("password", account.password()).toString();
        var result = send("POST", "/api/v1/auth/login", null, data);
        assertThat(result.statusCode()).isEqualTo(200);
        var body = json.readTree(result.body());
        var token = body.path("accessToken").asText();
        assertThat(token.startsWith("st_")).isTrue();
        return new Session("Bearer " + token, Instant.parse(body.path("expiresAt").asText()));
    }


    private int activeCount(String topic) {
        return runtime.queryForObject("SELECT count(id) FROM public.faqs WHERE subtopic=? AND is_active",
                Integer.class, topic);
    }

    private JsonNode read(UUID id) throws Exception {
        return json.readTree(runtime.queryForObject("SELECT to_jsonb(f)::text FROM public.faqs f WHERE id=?", String.class, id));
    }

    private FaqMatchResult match(String question) {
        return matcher.match(question, Intent.SHIPPING_INFO);
    }

    private DecisionResult decide(String question, Intent intent) {
        return decisions.decide(question, new MlAnalysis(intent, new BigDecimal("0.95"), "synthetic-be34", List.of()));
    }

    private String render(String question, Intent intent) {
        var result = new BotReplyRenderer().render(decide(question, intent));
        assertThat(result.status()).isEqualTo(BotReplyRenderer.Status.RENDERED);
        return result.content();
    }

    private JsonNode create(String auth, String intent, String topic, String question, String answer, Boolean active)
            throws Exception {
        var response = send("POST", PATH, auth, createBody(intent, topic, question, answer, active));
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        var body = json.readTree(response.body());
        assertThat(response.headers().firstValue("Location")).contains(PATH + "/" + id(body));
        return body;
    }

    private String createBody(String intent, String topic, String question, String answer, Boolean active) {
        var value = json.createObjectNode().put("intentCode", intent).put("subtopic", topic)
                .put("question", question).put("answerTemplate", answer);
        if (active != null) {
            value.put("isActive", active);
        }
        return value.toString();
    }

    private JsonNode patch(String auth, UUID id, String data) throws Exception {
        var result = send("PATCH", PATH + "/" + id, auth, data);
        assertThat(result.statusCode()).isEqualTo(200);
        return json.readTree(result.body());
    }

    private JsonNode page(String path, String auth) throws Exception {
        var result = send("GET", path, auth, null);
        assertThat(result.statusCode()).isEqualTo(200);
        return json.readTree(result.body());
    }

    private static List<JsonNode> items(JsonNode page) {
        var rows = new ArrayList<JsonNode>();
        page.path("faqs").forEach(rows::add);
        return rows;
    }

    private static Set<String> keys(JsonNode value) {
        var fields = new HashSet<String>();
        value.fieldNames().forEachRemaining(fields::add);
        return fields;
    }

    private static UUID id(JsonNode product) {
        return UUID.fromString(product.path("id").asText());
    }

    private static Instant timestamp(JsonNode product) {
        return Instant.parse(product.path("updatedAt").asText());
    }

    private void error(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(json.readTree(response.body()).path("code").asText()).isEqualTo(code);
        if (status == 401) {
            assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer realm=\"staff\"");
        }
    }

    private HttpResponse<String> send(String method, String path, String auth, String body) throws Exception {
        return sendPublisher(method, path, auth, body == null ? null : HttpRequest.BodyPublishers.ofString(body));
    }

    private HttpResponse<String> sendPublisher(String method, String path, String auth, HttpRequest.BodyPublisher body)
            throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
        if (auth != null) {
            builder.header("Authorization", auth);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json");
        }
        return http.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : body).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String encode(String q) {
        return URLEncoder.encode(q, StandardCharsets.UTF_8);
    }

    private static void assertIdentity(JdbcTemplate jdbc, String role) {
        assertThat(jdbc.queryForObject("""
                SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                       host(inet_server_addr()) || ':' || inet_server_port()
                """, String.class)).isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private record Account(UUID id, String email, String password) { }
    private record Session(String bearer, Instant expiresAt) { }

    @TestConfiguration
    @Profile("be34-it")
    static class Fixtures {
        @Bean ScenarioClock scenarioClock() { return new ScenarioClock(); }
    }

    static final class ScenarioClock extends Clock {
        private volatile Instant now = Instant.parse("2030-01-01T00:00:00Z");

        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }
}
