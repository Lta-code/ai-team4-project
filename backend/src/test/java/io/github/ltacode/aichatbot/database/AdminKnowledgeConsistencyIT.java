package io.github.ltacode.aichatbot.database;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode;
import io.github.ltacode.aichatbot.decision.DecisionResult;
import io.github.ltacode.aichatbot.faq.FaqMatchResult;
import io.github.ltacode.aichatbot.faq.FaqMatchingService;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.product.ProductFacts;
import io.github.ltacode.aichatbot.product.ProductLookupResult;
import io.github.ltacode.aichatbot.product.ProductLookupService;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H",
        "chatbot.decision.confidence-threshold=0.80"
})
@ActiveProfiles({"test", "be35-it"})
@Import(AdminKnowledgeConsistencyIT.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AdminKnowledgeConsistencyIT {
    private static final String DB = Be43PostgresTarget.database("ai_chatbot_be35_it");
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String PUBLIC = "/api/v1/products";
    private static final String PRODUCTS = "/api/v1/admin/products";
    private static final String FAQS = "/api/v1/admin/faqs";
    private static final Set<String> PUBLIC_FIELDS = Set.of("id", "sku", "name", "category", "price", "stockQty", "attributes");
    private static final Set<String> FAQ_FIELDS = Set.of("id", "intentCode", "subtopic", "question", "answerTemplate",
            "isActive", "updatedAt");
    private static final String FEE = "Phí ship bao nhiêu?";
    private static final String PRODUCT = "RT-PK-830";
    private static final String PRODUCT_NAME = "Chuột Test BE35 Base";
    private static final String PUBLIC_PRODUCT = PUBLIC + "?q=" + PRODUCT;
    private static final String ANSWER = "  Mẫu fixture FAQ.\nDòng thứ hai.  ";
    private static final Argon2PasswordEncoder PASSWORD_ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private FaqMatchingService matcher;
    @Autowired private AiDecisionProvider decisions;
    @Autowired private GuestTokenService guestTokens;
    @Autowired private ScenarioClock clock;
    @Autowired private ProductLookupService lookup;
    @MockitoSpyBean private JdbcClient jdbc;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .version(HttpClient.Version.HTTP_1_1).build();
    private DriverManagerDataSource fixtureConnection;
    private JdbcTemplate fixture;
    private JdbcTemplate independent;
    private final Map<UUID, Instant> createdAt = new LinkedHashMap<>();

    @DynamicPropertySource
    static void guardTarget(DynamicPropertyRegistry registry) {
        if (Be43PostgresTarget.enabled()) {
            Be43PostgresTarget.register(registry);
            return;
        }
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv(Be43PostgresTarget.fixturePrefix("BE35_FIXTURE_") + "USERNAME"))) {
            throw new IllegalStateException("Use the exact approved BE-35 disposable identities");
        }
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
    }

    @BeforeAll
    void verifyTargetAndFixture() {
        fixtureConnection = new DriverManagerDataSource(URL, FIXTURE,
                Objects.requireNonNull(System.getenv(Be43PostgresTarget.fixturePrefix("BE35_FIXTURE_") + "PASSWORD"), "Fixture credential required"));
        fixture = new JdbcTemplate(fixtureConnection);
        independent = new JdbcTemplate(new DriverManagerDataSource(URL, APP,
                Objects.requireNonNull(System.getenv("DB_PASSWORD"), "Application credential required")));
        assertIdentity(runtime, APP);
        assertIdentity(fixture, FIXTURE);
        assertIdentity(independent, APP);
        assertThat(independent.queryForObject("SHOW default_transaction_isolation", String.class)).isEqualTo("read committed");
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.products", Integer.class)).isZero();
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.faqs", Integer.class)).isZero();
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.staff_users", Integer.class)).isZero();
        if (Be43PostgresTarget.enabled()) {
            Be43PostgresTarget.requireV2(runtime);
        } else {
            assertThat(runtime.queryForObject("""
                    SELECT position('GREETING' in pg_get_constraintdef(oid))=0 FROM pg_constraint
                    WHERE conname='ck_intent_predictions_intent' AND conrelid='public.intent_predictions'::regclass
                    """, Boolean.class)).isTrue();
        }
    }



    @AfterAll
    void writeStaffTimestampExpectationsForIndependentOwnerCheck() throws Exception {
        assertThat(createdAt).isNotEmpty();
        var evidence = Path.of("target", Be43PostgresTarget.enabled() ? "be43-final" : "be35-final", "staff-created-at.expected");
        Files.createDirectories(evidence.getParent());
        Files.write(evidence, createdAt.entrySet().stream().map(e -> e.getKey() + "|" + e.getValue()).toList());
    }

    @Test
    void realSecurityChainForAllAdminOperationsAndIdenticalPublicProjection() throws Exception {
        var admin = account("ADMIN");
        String adminToken = login(admin).bearer();
        var staffAccount = account("STAFF");
        String staff = login(staffAccount).bearer();
        var guest = guest();

        var active = create(PRODUCTS, adminToken, """
                {"sku":"rt-pk-810","name":"BE35 ACL active","category":"phu_kien","attributes":{"connection":"Bluetooth"}}
                """);
        create(PRODUCTS, adminToken, """
                {"sku":"rt-pk-811","name":"BE35 ACL inactive","isActive":false}
                """);
        var faq = create(FAQS, adminToken, faqBody("ACL", "Acl fixture?", "Static fixture."));
        var publicQuery = PUBLIC + "?q=" + encode("BE35 ACL") + "&pageSize=1";
        var page = get(publicQuery, null);
        var items = rows(page, "products");
        assertThat(items).hasSize(1);
        assertThat(keys(items.getFirst())).isEqualTo(PUBLIC_FIELDS);
        assertThat(id(items.getFirst())).isEqualTo(id(active));
        assertThat(page.path("pageSize").asInt()).isOne();
        assertThat(page.path("hasMore").asBoolean()).isFalse();
        for (String credential : List.of(guest, staff, adminToken, "Bearer invalid")) {
            assertThat(get(publicQuery, credential)).isEqualTo(page);
        }
        error(send("GET", PUBLIC + "?page=1000", null, null), 400, "VALIDATION_ERROR");
        error(send("GET", PUBLIC + "?q=x&q=y", adminToken, null), 400, "VALIDATION_ERROR");
        assertThat(rows(get(publicQuery + "&page=999", staff), "products")).isEmpty();
        assertThat(rows(get(PRODUCTS + "?q=" + encode("BE35 ACL"), adminToken), "products")).hasSize(2);
        assertThat(rows(get(FAQS + "?subtopic=acl", adminToken), "faqs")).hasSize(1);
        patch(PRODUCTS, id(active), adminToken, "{\"name\":\"BE35 ACL maintained\"}");
        patch(FAQS, id(faq), adminToken, "{\"question\":\"ACL maintained?\"}");

        var expired = login(admin);
        clock.now = expired.expiresAt();
        String revoked = login(admin).bearer();
        assertThat(send("POST", "/api/v1/auth/logout", revoked, null).statusCode()).isEqualTo(200);
        adminToken = login(admin).bearer();
        staff = login(staffAccount).bearer();
        var inactive = account("ADMIN");
        String inactiveToken = login(inactive).bearer();
        changeAccount(inactive.id(), "ADMIN", false);
        var demoted = account("ADMIN");
        String demotedToken = login(demoted).bearer();
        changeAccount(demoted.id(), "STAFF", true);
        var baseline = knowledgeSnapshot();

        var endpoints = List.of(
                new Operation("GET", PRODUCTS, null),
                new Operation("POST", PRODUCTS, "{\"sku\":\"RT-PK-812\",\"name\":\"Denied fixture\"}"),
                new Operation("PATCH", PRODUCTS + "/" + id(active), "{\"stockQty\":9}"),
                new Operation("GET", FAQS, null),
                new Operation("POST", FAQS, faqBody("DENIED", "Denied fixture?", "Static.")),
                new Operation("PATCH", FAQS + "/" + id(faq), "{\"answerTemplate\":\"Denied fixture.\"}"));
        for (var op : endpoints) {
            for (String invalid : new String[]{null, guest, "Bearer invalid", expired.bearer(), revoked, inactiveToken}) {
                error(send(op.method(), op.path(), invalid, op.body()), 401, "UNAUTHENTICATED");
            }
            for (String forbidden : List.of(staff, demotedToken)) {
                error(send(op.method(), op.path(), forbidden, op.body()), 403, "FORBIDDEN");
            }
        }
        error(send("POST", PRODUCTS, staff, "{\"sku\":\"RT-PK-813\",\"name\":\"Forged role\",\"role\":\"ADMIN\"}",
                Map.of("X-Role", "ADMIN", "X-Staff-Id", admin.id().toString())), 403, "FORBIDDEN");
        error(send("PATCH", FAQS + "/" + id(faq), adminToken, "{\"role\":\"ADMIN\",\"id\":\"" + id(faq) + "\"}"),
                400, "VALIDATION_ERROR");
        error(send("POST", PRODUCTS, adminToken, "{\"sku\":\"RT-PK-813\",\"name\":\"Bad price\",\"price\":\"-1.00\"}"),
                400, "VALIDATION_ERROR");
        error(send("POST", FAQS, adminToken, faqBody("BAD_TEMPLATE", "Bad template?", "{{first}}")),
                400, "VALIDATION_ERROR");
        error(send("GET", FAQS + "?page=1&page=2", adminToken, null), 400, "VALIDATION_ERROR");
        error(send("PATCH", PRODUCTS + "/invalid-uuid", adminToken, "{\"stockQty\":1}"), 400, "VALIDATION_ERROR");
        assertThat(knowledgeSnapshot()).isEqualTo(baseline);
        System.out.println("BE35 ACL PASS | E-01 exact seven fields across Anonymous, persisted Guest credential, real STAFF/ADMIN | active-only and validated paging");
        System.out.println("BE35 ADMIN ACL PASS | six routes via real chain | inactive/expired/revoked/demoted/forged denied | independent snapshot unchanged");
    }

    @Test
    void productLifecycleChecksLookupAndConcurrentCommittedSnapshots() throws Throwable {
        String admin = login(account("ADMIN")).bearer();
        var product = create(PRODUCTS, admin, """
                {"sku":" rt-pk-830 ","name":"Chuột Test BE35 Base","category":"phu_kien"}
                """);
        UUID id = id(product);
        assertThat(product.path("sku").asText()).isEqualTo(PRODUCT);
        assertProduct(null, null);
        assertThat(decide("Giá RT-PK-830 bao nhiêu?", Intent.PRODUCT_INFO, "0.95").decision()).isEqualTo(PredictionDecision.HANDOFF);

        fixture.update("""
                INSERT INTO public.products(sku,name,attributes_json)
                VALUES ('RT-PK-831',?,'{"source":{"origin":"synthetic"},"brand":"fixture","connection":"Bluetooth"}')
                """, PRODUCT_NAME + " Pro");
        UUID withSource = independent.queryForObject("SELECT id FROM public.products WHERE sku='RT-PK-831'", UUID.class);
        patch(PRODUCTS, withSource, admin, "{\"attributes\":{\"connection\":\"USB có dây\"}}");
        var provenance = json.readTree(independent.queryForObject(
                "SELECT attributes_json::text FROM public.products WHERE id=?", String.class, withSource));
        assertThat(provenance.path("source").path("origin").asText()).isEqualTo("synthetic");
        assertThat(provenance.path("brand").asText()).isEqualTo("fixture");
        var publicCandidates = rows(get(PUBLIC + "?q=" + encode(PRODUCT_NAME), null), "products");
        assertThat(publicCandidates).hasSize(2);
        assertThat(productBySku(publicCandidates, "RT-PK-831").path("attributes"))
                .isEqualTo(json.readTree("{\"connection\":\"USB có dây\"}"));
        assertThat(findProduct(List.of(PRODUCT_NAME), List.of()).products()).extracting(ProductFacts::id).containsExactly(id);

        error(send("POST", PRODUCTS, admin, "{\"sku\":\"rt-pk-830\",\"name\":\"Duplicate\"}"), 409, "DUPLICATE_SKU");
        var products = new WriteTarget("products", "UPDATE public.products AS p SET", id,
                "UPDATE public.products SET price=-1 WHERE id=?");
        var changed = guardedPatch(products, admin, PRODUCTS, """
                {"price":"0.00","stockQty":0,"attributes":{"connection":"Bluetooth"}}
                """, Map.of("price","0.00","stock_qty","0"), false, () -> assertProduct(null, null));
        assertThat(changed.path("price").asText()).isEqualTo("0.00");
        assertProduct("0.00", 0);
        assertThat(rows(get(PUBLIC_PRODUCT, null), "products").getFirst().path("attributes").path("connection").asText())
                .isEqualTo("Bluetooth");
        assertThat(findProduct(List.of(), List.of(PRODUCT)).products().getFirst().attributes().connection()).isEqualTo("Bluetooth");
        var priced = decide("Giá RT-PK-830 bao nhiêu?", Intent.PRODUCT_INFO, "0.95");
        assertThat(priced.decision()).isEqualTo(PredictionDecision.AUTO_REPLY);
        assertThat(new BotReplyRenderer().render(priced).content()).contains("0", "VND");
        assertThat(decide("Giá RT-PK-830 bao nhiêu?", Intent.PRODUCT_INFO, "0.10").reasonCode()).isEqualTo(ReasonCode.LOW_CONFIDENCE);
        guardedPatch(products, admin, PRODUCTS, "{\"price\":\"200.00\",\"stockQty\":7}",
                Map.of("price", "200.00", "stock_qty", "7"), true, () -> assertProduct("0.00", 0));
        assertProduct("0.00", 0);

        var hidden = patch(PRODUCTS, id, admin, "{\"isActive\":false}");
        assertThat(hidden.path("isActive").asBoolean()).isFalse();
        assertThat(rows(get(PUBLIC_PRODUCT, null), "products")).isEmpty();
        assertThat(findProduct(List.of(), List.of(PRODUCT)).outcome()).isEqualTo(ProductLookupResult.Outcome.NOT_FOUND);
        assertThat(findProduct(List.of(PRODUCT_NAME), List.of()).outcome()).isEqualTo(ProductLookupResult.Outcome.CANDIDATE_MATCH);
        assertThat(decide("Giá RT-PK-830 bao nhiêu?", Intent.PRODUCT_INFO, "0.95").reasonCode()).isEqualTo(ReasonCode.PRODUCT_NOT_FOUND);
        assertThat(id(patch(PRODUCTS, id, admin, "{\"isActive\":true}"))).isEqualTo(id);
        assertProduct("0.00", 0);
        System.out.println("BE35 PRODUCT PASS | ADMIN lifecycle | E-01 browse vs BE-22 exact | NULL vs zero, SKU, managed attributes and protected provenance");
    }

    @Test
    void faqLifecycleChecksMatcherRendererAndConcurrentCommittedSnapshots() throws Throwable {
        String admin = login(account("ADMIN")).bearer();
        var faq = create(FAQS, admin, json.createObjectNode().put("intentCode", "SHIPPING_POLICY")
                .put("subtopic", "shipping_fee").put("question", FEE).put("answerTemplate", ANSWER).toString());
        UUID id = id(faq);
        assertThat(keys(faq)).isEqualTo(FAQ_FIELDS);
        assertFaq(id, FEE, ANSWER, admin);
        var statuses = new WriteTarget("faqs", "UPDATE public.faqs", id,
                "UPDATE public.faqs SET answer_template=' ' WHERE id=?");
        String newQuestion = "Câu hỏi phí fixture mới?";
        String newAnswer = "Mẫu FAQ đã cập nhật.";
        guardedPatch(statuses, admin, FAQS, json.createObjectNode()
                        .put("question",newQuestion).put("answerTemplate",newAnswer).toString(),
                Map.of("question",newQuestion,"answer_template",newAnswer), false, () -> assertFaq(id, FEE, ANSWER, admin));
        assertFaq(id, newQuestion, newAnswer, admin);
        guardedPatch(statuses, admin, FAQS, "{\"question\":\"Rollback fixture?\",\"answerTemplate\":\"Must roll back.\"}",
                Map.of("question","Rollback fixture?","answer_template","Must roll back."),
                true, () -> assertFaq(id, newQuestion, newAnswer, admin));
        assertFaq(id, newQuestion, newAnswer, admin);

        error(send("POST", FAQS, admin, """
                {"intentCode":"SHIPPING_POLICY","subtopic":"shipping_fee","question":"Duplicate?","answerTemplate":"Fixture."}
                """), 409, "FAQ_ACTIVE_CONFLICT");
        assertThat(patch(FAQS, id, admin, "{\"isActive\":false}").path("isActive").asBoolean()).isFalse();
        assertThat(matcher.match(FEE, Intent.SHIPPING_INFO).outcome()).isEqualTo(FaqMatchResult.Outcome.FAQ_NOT_AVAILABLE);
        assertThat(decide(FEE, Intent.SHIPPING_INFO, "0.95").decision()).isEqualTo(PredictionDecision.HANDOFF);
        assertThat(id(patch(FAQS, id, admin, "{\"isActive\":true}"))).isEqualTo(id);
        assertFaq(id, newQuestion, newAnswer, admin);
        create(FAQS, admin, """
                {"intentCode":"SHIPPING_POLICY","subtopic":"BE35_OUTSIDE_ROUTING","question":"Bao lâu thì nhận được hàng?","answerTemplate":"Synthetic literal."}
                """);
        assertThat(decide("Bao lâu thì nhận được hàng?", Intent.SHIPPING_INFO, "0.95").reasonCode())
                .isEqualTo(ReasonCode.FAQ_NOT_AVAILABLE);
        assertThat(decide("phí và thời gian giao hàng", Intent.SHIPPING_INFO, "0.95").decision())
                .isEqualTo(PredictionDecision.CLARIFY);
        error(send("PATCH", FAQS + "/" + id, admin, "{\"answerTemplate\":\"{{unsafe}}\"}"), 400, "VALIDATION_ERROR");
        assertFaq(id, newQuestion, newAnswer, admin);
        System.out.println("BE35 FAQ PASS | ADMIN lifecycle | BE-23/24 renderer and literal answer | inactive and unrouted rows stay ineligible | SHIPPING_TIME absent");
    }

    private JsonNode guardedPatch(WriteTarget target, String auth, String path, String body, Map<String, String> tentative,
                                  boolean rollback, Executable readers) throws Throwable {
        var paused = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var writer = new AtomicReference<Stamp>();
        var completed = new AtomicReference<Integer>();
        var faultState = new AtomicReference<String>();
        var before = row(independent, target);
        doAnswer(call -> {
            var statement = call.callRealMethod();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    assertThat(readOnly).isFalse();
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                    var stamp = stamp();
                    assertThat(stamp.isolation()).isEqualTo("read committed");
                    var own = row(runtime, target);
                    assertFields(own.body(), tentative);
                    assertThat(own.pid()).isEqualTo(stamp.pid());
                    writer.set(stamp);
                    paused.countDown();
                    try {
                        assertThat(resume.await(4, TimeUnit.SECONDS)).as("reader must release writer").isTrue();
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Interrupted checkpoint", failure);
                    }
                    assertThat(stamp()).isEqualTo(stamp);
                    if (rollback) {
                        try {
                            runtime.update(target.badSql(), target.id());
                            throw new AssertionError("Expected real PostgreSQL CHECK failure");
                        } catch (DataIntegrityViolationException failure) {
                            var sql = (SQLException) failure.getMostSpecificCause();
                            faultState.set(sql.getSQLState());
                            assertThat(faultState.get()).isEqualTo("23514");
                            throw failure;
                        }
                    }
                }

                @Override
                public void afterCompletion(int status) {
                    completed.set(status);
                }
            });
            return statement;
        }).when(jdbc).sql(startsWith(target.sqlPrefix()));

        try (var worker = Executors.newVirtualThreadPerTaskExecutor()) {
            var request = worker.submit(() -> send("PATCH", path + "/" + target.id(), auth, body));
            try {
                assertThat(paused.await(4, TimeUnit.SECONDS)).as("writer reached actual beforeCommit").isTrue();
                assertThat(request.isDone()).isFalse();
                var concurrent = row(independent, target);
                assertThat(concurrent.pid()).isNotEqualTo(writer.get().pid());
                assertThat(concurrent.body()).isEqualTo(before.body());
                readers.execute();
            } finally {
                resume.countDown();
            }
            var response = request.get(10, TimeUnit.SECONDS);
            var persisted = row(independent, target).body();
            if (rollback) {
                error(response, 500, "INTERNAL_ERROR");
                assertThat(response.body()).doesNotContain("23514", "constraint");
                assertThat(completed.get()).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
                assertThat(faultState.get()).isEqualTo("23514");
                assertThat(persisted).isEqualTo(before.body());
            } else {
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(completed.get()).isEqualTo(TransactionSynchronization.STATUS_COMMITTED);
                assertFields(persisted, tentative);
            }
            System.out.printf("BE35 CONCURRENCY PASS | %s | same writer xid confirmed | independent connection read old tuple | %s%n",
                    target.table(), rollback ? "CHECK 23514 and rollback preserved old tuple" : "fresh read saw committed tuple");
            return json.readTree(response.body());
        } finally {
            reset(jdbc);
        }
    }

    private void assertFields(JsonNode body, Map<String, String> expected) {
        expected.forEach((key, value) -> {
            var field = body.path(key);
            if (key.equals("price")) {
                assertThat(field.isNumber()).isTrue();
                assertThat(field.decimalValue()).isEqualByComparingTo(value);
            } else {
                assertThat(field.asText()).isEqualTo(value);
            }
        });
    }

    private ReadRow row(JdbcTemplate connection, WriteTarget target) {
        return connection.queryForObject("SELECT pg_backend_pid(), to_jsonb(k)::text FROM public." + target.table()
                + " k WHERE id=?", (rs, index) -> {
                    try {
                        return new ReadRow(rs.getInt(1), json.readTree(rs.getString(2)));
                    } catch (java.io.IOException failure) {
                        throw new SQLException("Invalid synthetic row projection", failure);
                    }
                }, target.id());
    }

    private Stamp stamp() {
        return runtime.queryForObject("""
                SELECT pg_backend_pid(), txid_current(), current_setting('transaction_isolation')
                """, (rs, index) -> new Stamp(rs.getInt(1), rs.getLong(2), rs.getString(3)));
    }

    private void assertProduct(String price, Integer stock) throws Exception {
        var publicProduct = rows(get(PUBLIC_PRODUCT, null), "products").getFirst();
        assertThat(publicProduct.path("price").isNull() ? null : publicProduct.path("price").asText()).isEqualTo(price);
        assertThat(publicProduct.path("stockQty").isNull() ? null : publicProduct.path("stockQty").asInt()).isEqualTo(stock);
        var found = findProduct(List.of(), List.of(PRODUCT));
        assertThat(found.outcome()).isEqualTo(ProductLookupResult.Outcome.RESOLVED);
        var fact = found.products().getFirst();
        assertThat(fact.price() == null ? null : fact.price().toPlainString()).isEqualTo(price);
        assertThat(fact.stockQty()).isEqualTo(stock);
    }

    private void assertFaq(UUID id, String question, String answer, String admin) throws Exception {
        var listed = rows(get(FAQS + "?intentCode=SHIPPING_POLICY&subtopic=shipping_fee",admin), "faqs").getFirst();
        assertThat(id(listed)).isEqualTo(id);
        assertThat(listed.path("question").asText()).isEqualTo(question);
        assertThat(listed.path("answerTemplate").asText()).isEqualTo(answer);
        var match = matcher.match(FEE, Intent.SHIPPING_INFO);
        assertThat(match.outcome()).isEqualTo(FaqMatchResult.Outcome.MATCHED);
        assertThat(match.evidence().id()).isEqualTo(id);
        var decision = decide(FEE, Intent.SHIPPING_INFO, "0.95");
        assertThat(decision.decision()).isEqualTo(PredictionDecision.AUTO_REPLY);
        var rendered = new BotReplyRenderer().render(decision);
        assertThat(rendered.status()).isEqualTo(BotReplyRenderer.Status.RENDERED);
        assertThat(rendered.content()).isEqualTo(answer);
    }

    private ProductLookupResult findProduct(List<String> names, List<String> skus) {
        return lookup.lookup(Intent.PRODUCT_INFO, new SlotExtractionResult("Synthetic fixture", List.of(), names, skus,
                List.of(), new SlotExtractionResult.Attributes(List.of(), List.of(),List.of(), List.of()),
                List.of(), List.of(),List.of()));
    }

    private DecisionResult decide(String question, Intent intent, String confidence) {
        return decisions.decide(question, new MlAnalysis(intent,new BigDecimal(confidence), "synthetic-be35", List.of()));
    }

    private Map<String, List<String>> knowledgeSnapshot() {
        return Map.of("products", independent.queryForList("SELECT to_jsonb(p)::text FROM public.products p ORDER BY id", String.class),
                "faqs", independent.queryForList("SELECT to_jsonb(f)::text FROM public.faqs f ORDER BY id", String.class));
    }

    private Account account(String role) throws SQLException {
        String email = "be35-" + UUID.randomUUID() + "@example.invalid";
        String password = UUID.randomUUID().toString();
        String hash = PASSWORD_ENCODER.encode(password);
        try (Connection connection = fixtureConnection.getConnection()) {
            connection.setAutoCommit(false);
            Instant timestamp;
            try (var query = connection.createStatement(); var result = query.executeQuery("SELECT CURRENT_TIMESTAMP")) {
                assertThat(result.next()).isTrue();
                timestamp = result.getObject(1, OffsetDateTime.class).toInstant();
            }
            UUID id;
            try (var insert = connection.prepareStatement("""
                    INSERT INTO public.staff_users(email,password_hash,role) VALUES (?,?,?) RETURNING id
                    """)) {
                insert.setString(1,email);
                insert.setString(2,hash);
                insert.setString(3,role);
                try (var row = insert.executeQuery()) {
                    assertThat(row.next()).isTrue();
                    id = row.getObject(1, UUID.class);
                }
            }
            connection.commit();
            createdAt.put(id,timestamp);
            return new Account(id, email, password);
        }
    }

    private String guest() {
        var token = guestTokens.issue();
        assertThat(fixture.update("""
                INSERT INTO public.customer_sessions(public_token_hash,created_at,expires_at) VALUES (?,?,?)
                """, token.tokenHash(), token.createdAt().atOffset(ZoneOffset.UTC),
                token.expiresAt().atOffset(ZoneOffset.UTC))).isOne();
        return "Guest " + token.rawToken();
    }

    private String faqBody(String topic, String question, String answer) {
        return json.createObjectNode().put("intentCode","OTHER").put("subtopic",topic)
                .put("question",question).put("answerTemplate",answer).toString();
    }

    private JsonNode create(String path, String auth, String data) throws Exception {
        var result = send("POST",path,auth,data);
        assertThat(result.statusCode()).isEqualTo(201);
        var body = json.readTree(result.body());
        assertThat(result.headers().firstValue("Location")).contains(path + "/" + id(body));
        return body;
    }

    private JsonNode patch(String path, UUID id, String auth, String data) throws Exception {
        var result = send("PATCH",path + "/" + id,auth,data);
        assertThat(result.statusCode()).isEqualTo(200);
        return json.readTree(result.body());
    }

    private JsonNode get(String path, String auth) throws Exception {
        var result = send("GET",path,auth,null);
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.headers().firstValue("Cache-Control")).contains("no-store");
        return json.readTree(result.body());
    }

    private static List<JsonNode> rows(JsonNode response, String field) {
        var rows = new ArrayList<JsonNode>();
        response.path(field).forEach(rows::add);
        return rows;
    }

    private static JsonNode productBySku(List<JsonNode> rows, String sku) {
        return rows.stream().filter(row -> sku.equals(row.path("sku").asText())).findFirst().orElseThrow();
    }

    private record Operation(String method, String path, String body) { }
    private record WriteTarget(String table, String sqlPrefix, UUID id, String badSql) { }
    private record Stamp(int pid, long xid, String isolation) { }
    private record ReadRow(int pid, JsonNode body) { }

    private void changeAccount(UUID id, String role, boolean active) {
        assertThat(fixture.update("UPDATE public.staff_users SET role=?,is_active=? WHERE id=?", role, active, id)).isOne();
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


    private static Set<String> keys(JsonNode value) {
        var fields = new HashSet<String>();
        value.fieldNames().forEachRemaining(fields::add);
        return fields;
    }

    private static UUID id(JsonNode product) {
        return UUID.fromString(product.path("id").asText());
    }

    private void error(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(json.readTree(response.body()).path("code").asText()).isEqualTo(code);
        if (status == 401) {
            assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer realm=\"staff\"");
        }
    }

    private HttpResponse<String> send(String method, String path, String auth, String body) throws Exception {
        return send(method, path, auth, body, Map.of());
    }

    private HttpResponse<String> send(String method, String path, String auth, String body, Map<String, String> headers)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
        if (auth != null) {
            request.header("Authorization", auth);
        }
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        headers.forEach(request::header);
        return http.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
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
    @Profile("be35-it")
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
