package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static io.github.ltacode.aichatbot.product.AdminProductController.PATH;
import static io.github.ltacode.aichatbot.product.ProductLookupServiceTest.simple;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H"
})
@ActiveProfiles("test")
@Import(AdminProductIT.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AdminProductIT {
    private static final String DB = "ai_chatbot_be33_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String PUBLIC = "/api/v1/products";
    private static final Set<String> PRODUCT_FIELDS = Set.of("id", "sku", "name", "category", "price", "stockQty",
            "attributes", "isActive", "createdAt", "updatedAt");
    private static final Argon2PasswordEncoder PASSWORD_ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private ProductLookupService lookup;
    @Autowired private GuestTokenService guestTokens;
    @Autowired private ScenarioClock clock;
    @MockitoSpyBean private AdminProductRepository products;
    @MockitoSpyBean private StaffAccountLock accounts;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .version(HttpClient.Version.HTTP_1_1).build();
    private DriverManagerDataSource fixtureConnection;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void guardTarget(DynamicPropertyRegistry registry) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE33_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use the exact approved BE-33 disposable identities");
        }
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
    }

    @BeforeAll
    void verifyTargetAndFixture() {
        fixtureConnection = new DriverManagerDataSource(URL, FIXTURE,
                Objects.requireNonNull(System.getenv("BE33_FIXTURE_PASSWORD"), "Fixture credential required"));
        fixture = new JdbcTemplate(fixtureConnection);
        assertIdentity(runtime, APP);
        assertIdentity(fixture, FIXTURE);
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.products", Integer.class)).isZero();
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.staff_users", Integer.class)).isZero();
        assertThat(runtime.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0 FROM pg_constraint
                WHERE conname='ck_intent_predictions_intent' AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
    }

    @Test
    void committedCrudPreservesUnknownValuesSourceAndBothReadPaths() throws Exception {
        String auth = login(account("ADMIN")).bearer();
        var created = postProduct(auth, "  rt-dt-901\u00a0", "Điện thoại BE33 flow");
        UUID id = id(created);
        assertThat(created.path("sku").asText()).isEqualTo("RT-DT-901");
        assertThat(keys(created)).isEqualTo(PRODUCT_FIELDS);
        assertThat(created.path("category").isNull() && created.path("price").isNull()
                && created.path("stockQty").isNull() && created.path("attributes").isEmpty()).isTrue();
        assertThat(created.path("isActive").asBoolean()).isTrue();
        assertThat(created.path("createdAt")).isEqualTo(created.path("updatedAt"));
        assertThat(read(id).path("sku").asText()).isEqualTo("RT-DT-901");
        assertThat(find("RT-DT-901").outcome()).isEqualTo(Outcome.RESOLVED);
        assertThat(find("RT-DT-901").products().getFirst().stockQty()).isNull();
        assertThat(publicProduct("RT-DT-901").path("stockQty").isNull()).isTrue();

        var edited = patch(auth, id, """
                {"name":"Điện thoại BE33 flow Pro","category":"dien_thoai","price":"0.00","stockQty":0,
                 "attributes":{"ram_gb":8.0,"storage_gb":128}}
                """);
        assertThat(edited.path("price").asText()).isEqualTo("0.00");
        assertThat(edited.path("stockQty").intValue()).isZero();
        assertThat(edited.path("createdAt")).isEqualTo(created.path("createdAt"));
        assertThat(timestamp(edited)).isAfter(timestamp(created));
        assertThat(publicProduct("RT-DT-901").path("price").asText()).isEqualTo("0.00");
        assertThat(publicProduct("RT-DT-901").path("name").asText()).endsWith("Pro");
        assertThat(find("RT-DT-901").products().getFirst().stockQty()).isZero();
        assertThat(find("RT-DT-901").products().getFirst().price()).isEqualByComparingTo("0.00");
        assertThat(lookup.lookup(Intent.PRODUCT_INFO, simple(List.of("Điện thoại BE33 flow Pro"), List.of()))
                .products()).extracting(ProductFacts::id).containsExactly(id);

        var cleared = patch(auth, id, "{\"price\":null,\"stockQty\":null}");
        assertThat(cleared.path("price").isNull() && cleared.path("stockQty").isNull()).isTrue();
        assertThat(cleared.path("category").asText()).isEqualTo("dien_thoai");
        assertThat(cleared.path("attributes")).isEqualTo(edited.path("attributes"));
        assertThat(timestamp(cleared)).isAfter(timestamp(edited));
        assertThat(patch(auth, id, "{\"price\":null}")).isEqualTo(cleared);
        var beforeInvalid = read(id);
        error(send("PATCH", PATH + "/" + id, auth, "{\"name\":\"Must not persist\",\"price\":\"-1.00\"}"),
                400, "VALIDATION_ERROR");
        error(send("PATCH", PATH + "/" + id, auth, "{\"sku\":\"RT-DT-902\"}"), 400, "VALIDATION_ERROR");
        assertThat(read(id)).isEqualTo(beforeInvalid);
        error(send("PATCH", PATH + "/" + UUID.randomUUID(), auth, "{\"name\":\"Missing\"}"), 404, "NOT_FOUND");

        var dormant = patch(auth, id, "{\"isActive\":false}");
        assertThat(dormant.path("isActive").asBoolean()).isFalse();
        assertThat(read(id).path("is_active").asBoolean()).isFalse();
        assertThat(publicRows("RT-DT-901")).isEmpty();
        assertThat(find("RT-DT-901").outcome()).isEqualTo(Outcome.NOT_FOUND);
        error(send("POST", PATH, auth, createBody("rt-dt-901", "Inactive duplicate")), 409, "DUPLICATE_SKU");
        assertThat(items(page("GET", PATH + "?q=rt-dt-901&isActive=false", auth)).getFirst()).isEqualTo(dormant);
        assertThat(patch(auth, id, "{\"isActive\":true}").path("id").asText()).isEqualTo(id.toString());
        assertThat(publicProduct("RT-DT-901").path("stockQty").isNull()).isTrue();
        assertThat(find("RT-DT-901").outcome()).isEqualTo(Outcome.RESOLVED);

        var legacyId = legacy("RT-PK-901", "BE33 legacy source", """
                {"brand":"original","source":{"retailer":"fixture","availability":true},"ram_gb":8,"connection":"Bluetooth"}
                """);
        var rawBefore = read(legacyId).path("attributes_json");
        var replacement = patch(auth, legacyId, "{\"attributes\":{\"storage_gb\":64}}");
        assertThat(replacement.path("attributes")).isEqualTo(json.readTree("{\"storage_gb\":64}"));
        assertThat(read(legacyId).path("attributes_json").path("source")).isEqualTo(rawBefore.path("source"));
        assertThat(patch(auth, legacyId, "{\"attributes\":{}}").path("attributes").isEmpty()).isTrue();
        assertThat(read(legacyId).path("attributes_json")).isEqualTo(json.readTree("""
                {"brand":"original","source":{"retailer":"fixture","availability":true}}
                """));
        System.out.println("BE33 CRUD PASS | normalized SKU, full DTO, null/zero, no-op timestamp, inactive duplicate, provenance and BE22/32 after commit");
    }

    @Test
    void adminListFindsBothStatusesWithUnicodeSearchAndDeterministicPages() throws Exception {
        var auth = login(account("ADMIN")).bearer();
        assertThat(fixture.update("""
                INSERT INTO public.products(sku,name,category,is_active)
                VALUES ('RT-DT-910', ?, 'dien_thoai', true), ('RT-DT-911', ?, 'dien_thoai', false)
                """, "Điện\u00a0  thoại BE33 pagination", "ĐIỆN THOẠI BE33 PAGINATION Pro")).isEqualTo(2);
        var ordered = runtime.queryForList("""
                SELECT sku FROM public.products WHERE sku IN ('RT-DT-910','RT-DT-911') ORDER BY created_at,id
                """, String.class);
        assertThat(runtime.queryForObject("""
                SELECT count(DISTINCT created_at) FROM public.products WHERE sku IN ('RT-DT-910','RT-DT-911')
                """, Integer.class)).isOne();
        String search = PATH + "?q=" + encode("điện\u2003thoại BE33 pagination") + "&category=dien_thoai";
        var full = page("GET", search, auth);
        assertThat(keys(full)).isEqualTo(Set.of("products", "page", "pageSize", "hasMore"));
        assertThat(full.path("pageSize").intValue()).isEqualTo(50);
        assertThat(items(full)).extracting(node -> node.path("sku").asText()).containsExactlyElementsOf(ordered);
        var first = page("GET", search + "&pageSize=1", auth);
        var second = page("GET", search + "&page=1&pageSize=1", auth);
        assertThat(first.path("hasMore").asBoolean()).isTrue();
        assertThat(second.path("hasMore").asBoolean()).isFalse();
        assertThat(items(first).getFirst().path("sku").asText()).isEqualTo(ordered.getFirst());
        assertThat(items(second).getFirst().path("sku").asText()).isEqualTo(ordered.getLast());
        assertThat(items(page("GET", search + "&page=999&pageSize=100", auth))).isEmpty();
        assertThat(items(page("GET", search + "&isActive=true", auth)).getFirst().path("sku").asText()).isEqualTo("RT-DT-910");
        assertThat(items(page("GET", search + "&isActive=false", auth)).getFirst().path("sku").asText()).isEqualTo("RT-DT-911");
        assertThat(publicRows("RT-DT-911")).isEmpty();
        System.out.println("BE33 LIST PASS | both statuses, Unicode search, filter, UUID tie-break, no public inactive rows");
    }

    @Test
    void activeAdminIsRequiredAndSessionLifecycleIsEnforced() throws Exception {
        var admin = account("ADMIN");
        var staff = login(account("STAFF")).bearer();
        var guest = "Guest " + guestTokens.issue().rawToken();
        String validBody = createBody("RT-DT-920", "BE33 auth");
        for (String credential : new String[]{null, guest, "Bearer invalid"}) {
            error(send("GET", PATH, credential, null), 401, "UNAUTHENTICATED");
            error(send("POST", PATH, credential, validBody), 401, "UNAUTHENTICATED");
            error(send("PATCH", PATH + "/" + UUID.randomUUID(), credential, "{\"isActive\":false}"), 401, "UNAUTHENTICATED");
        }
        error(send("GET", PATH, staff, null), 403, "FORBIDDEN");
        error(send("POST", PATH, staff, validBody), 403, "FORBIDDEN");
        error(send("PATCH", PATH + "/" + UUID.randomUUID(), staff, "{\"isActive\":false}"), 403, "FORBIDDEN");

        var expired = login(admin);
        clock.now = expired.expiresAt();
        error(send("POST", PATH, expired.bearer(), validBody), 401, "UNAUTHENTICATED");
        String revoked = login(admin).bearer();
        assertThat(send("POST", "/api/v1/auth/logout", revoked, null).statusCode()).isEqualTo(200);
        error(send("POST", PATH, revoked, validBody), 401, "UNAUTHENTICATED");
        String current = login(admin).bearer();
        changeAccount(admin.id(), "STAFF", true);
        error(send("POST", PATH, current, validBody), 403, "FORBIDDEN");
        changeAccount(admin.id(), "ADMIN", false);
        error(send("POST", PATH, current, validBody), 401, "UNAUTHENTICATED");
        assertThat(countSku("RT-DT-920")).isZero();
        System.out.println("BE33 AUTH PASS | real login, Anonymous/Guest/Staff denied, expired/revoked/current role/inactive enforced");
    }

    @Test
    void concurrentNormalizedDuplicateProducesOneCommittedRow() throws Exception {
        String auth = login(account("ADMIN")).bearer();
        var bothReachedInsert = new CountDownLatch(2);
        doAnswer(call -> {
            bothReachedInsert.countDown();
            await(bothReachedInsert);
            return call.callRealMethod();
        }).when(products).insert(eq("RT-LT-930"), anyMap());
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            var one = tasks.submit(() -> send("POST", PATH, auth, createBody("  rt-lt-930", "BE33 duplicate one")));
            var two = tasks.submit(() -> send("POST", PATH, auth, createBody("RT-LT-930", "BE33 duplicate two")));
            var a = one.get(10, TimeUnit.SECONDS);
            var b = two.get(10, TimeUnit.SECONDS);
            assertThat(List.of(a.statusCode(), b.statusCode())).containsExactlyInAnyOrder(201, 409);
            error(a.statusCode() == 409 ? a : b, 409, "DUPLICATE_SKU");
        }
        assertThat(countSku("RT-LT-930")).isOne();
        System.out.println("BE33 DUPLICATE RACE PASS | both transactions reached INSERT | 201 + 409 | one normalized SKU row");
    }

    @Test
    void concurrentDisjointPatchPreservesBothCommittedEdits() throws Exception {
        String auth = login(account("ADMIN")).bearer();
        var id = id(postProduct(auth, "RT-DT-940", "BE33 concurrent base"));
        var firstHasLock = new CountDownLatch(1);
        var bothAttemptedLock = new CountDownLatch(2);
        doAnswer(call -> {
            bothAttemptedLock.countDown();
            return call.callRealMethod();
        }).when(products).lock(id);
        var updates = new AtomicInteger();
        doAnswer(call -> {
            if (updates.getAndIncrement() == 0) {
                firstHasLock.countDown();
                await(bothAttemptedLock);
            }
            return call.callRealMethod();
        }).when(products).update(eq(id), anyMap());
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = tasks.submit(() -> patch(auth, id, "{\"name\":\"BE33 concurrent committed\"}"));
            await(firstHasLock);
            var second = tasks.submit(() -> patch(auth, id, "{\"stockQty\":7}"));
            var one = first.get(10, TimeUnit.SECONDS);
            var two = second.get(10, TimeUnit.SECONDS);
            assertThat(timestamp(two)).isAfter(timestamp(one));
        }
        var committed = read(id);
        assertThat(committed.path("name").asText()).isEqualTo("BE33 concurrent committed");
        assertThat(committed.path("stock_qty").intValue()).isEqualTo(7);
        System.out.println("BE33 PATCH RACE PASS | same product row, separate transactions, both fields persisted");
    }

    @Test
    void realConstraintFailureRollsBackAlreadyExecutedPatch() throws Exception {
        String auth = login(account("ADMIN")).bearer();
        var id = id(postProduct(auth, "RT-DT-950", "BE33 rollback before"));
        var before = read(id);
        doAnswer(call -> {
            assertThat(((java.util.Optional<?>) call.callRealMethod())).isPresent();
            try {
                runtime.update("UPDATE public.products SET price=-1 WHERE id=?", id);
                throw new AssertionError("Expected actual PostgreSQL constraint failure");
            } catch (DataIntegrityViolationException failure) {
                assertThat(failure.getMostSpecificCause()).isInstanceOf(SQLException.class);
                assertThat(((SQLException) failure.getMostSpecificCause()).getSQLState()).isEqualTo("23514");
                System.out.println("BE33 ROLLBACK SQLSTATE | 23514 after real PATCH UPDATE");
                throw failure;
            }
        }).when(products).update(eq(id), anyMap());
        var response = send("PATCH", PATH + "/" + id, auth, "{\"name\":\"BE33 rollback must not persist\"}");
        error(response, 500, "INTERNAL_ERROR");
        assertThat(response.body()).doesNotContain("23514", "ck_products_price", "UPDATE");
        assertThat(read(id)).isEqualTo(before);
        System.out.println("BE33 ROLLBACK PASS | API 500 sanitized and independent committed row equals baseline");
    }

    @ParameterizedTest
    @CsvSource({"STAFF,true,403,FORBIDDEN", "ADMIN,false,401,UNAUTHENTICATED"})
    void currentAccountIsLockedBeforeProductInBothRaceOrders(String newRole, boolean active, int status, String code)
            throws Exception {
        var losing = account("ADMIN");
        var winning = account("ADMIN");
        String losingToken = login(losing).bearer();
        String winningToken = login(winning).bearer();
        String sku = active ? "RT-DT-960" : "RT-DT-961";
        var id = id(postProduct(winningToken, sku, "BE33 account race baseline"));
        var before = read(id);
        var atAccount = new CountDownLatch(1);
        doAnswer(call -> {
            atAccount.countDown();
            return call.callRealMethod();
        }).when(accounts).lockAdmin(losing.id());
        try (Connection change = fixtureConnection.getConnection(); var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            change.setAutoCommit(false);
            changeAccount(change, losing.id(), newRole, active);
            var request = tasks.submit(() -> send("PATCH", PATH + "/" + id, losingToken, "{\"stockQty\":11}"));
            try {
                await(atAccount);
                assertThat(request.isDone()).isFalse();
            } finally {
                change.commit();
            }
            error(request.get(10, TimeUnit.SECONDS), status, code);
        }
        assertThat(read(id)).isEqualTo(before);

        var productLocked = new CountDownLatch(1);
        var releaseProduct = new CountDownLatch(1);
        doAnswer(call -> {
            var result = call.callRealMethod();
            productLocked.countDown();
            await(releaseProduct);
            return result;
        }).when(products).lock(id);
        try (Connection change = fixtureConnection.getConnection(); var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            int pid;
            try (var statement = change.createStatement(); var result = statement.executeQuery("SELECT pg_backend_pid()")) {
                assertThat(result.next()).isTrue();
                pid = result.getInt(1);
            }
            var request = tasks.submit(() -> patch(winningToken, id, "{\"stockQty\":12}"));
            try {
                await(productLocked);
                var changed = tasks.submit(() -> changeAccount(change, winning.id(), newRole, active));
                try {
                    awaitBlocked(pid);
                } finally {
                    releaseProduct.countDown();
                }
                assertThat(request.get(10, TimeUnit.SECONDS).path("stockQty").intValue()).isEqualTo(12);
                assertThat(changed.get(10, TimeUnit.SECONDS)).isOne();
            } finally {
                releaseProduct.countDown();
            }
        }
        assertThat(read(id).path("stock_qty").intValue()).isEqualTo(12);
        error(send("PATCH", PATH + "/" + id, winningToken, "{\"stockQty\":13}"), status, code);
        System.out.println("BE33 ACCOUNT RACE PASS | " + code + " | account-first denies, write-first holds account until commit");
    }

    @Test
    void chunkedActualByteLimit() throws Exception {
        String auth = login(account("ADMIN")).bearer();
        String body = createBody("RT-LT-970", "BE33 chunked catalog");
        for (int limit : new int[]{8192, 8193}) {
            byte[] actual = (body + " ".repeat(limit - body.length())).getBytes(StandardCharsets.UTF_8);
            var publisher = HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(actual));
            assertThat(publisher.contentLength()).isEqualTo(-1);
            var response = sendPublisher("POST", PATH, auth, publisher);
            if (limit == 8192) {
                assertThat(response.statusCode()).isEqualTo(201);
            } else {
                error(response, 400, "VALIDATION_ERROR");
            }
        }
        assertThat(countSku("RT-LT-970")).isOne();
        System.out.println("BE33 BYTE LIMIT PASS | chunked 8192 -> 201, 8193 -> 400");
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
        String email = "be33-" + UUID.randomUUID() + "@example.invalid";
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

    private UUID legacy(String sku, String name, String attributes) {
        assertThat(fixture.update("""
                INSERT INTO public.products(sku,name,category,attributes_json,is_active)
                VALUES (?,?,'phu_kien',CAST(? AS jsonb),true)
                """, sku, name, attributes)).isOne();
        return runtime.queryForObject("SELECT id FROM public.products WHERE sku=?", UUID.class, sku);
    }

    private int countSku(String sku) {
        return runtime.queryForObject("SELECT count(id) FROM public.products WHERE sku=?", Integer.class, sku);
    }

    private JsonNode read(UUID id) throws Exception {
        return json.readTree(runtime.queryForObject("SELECT to_jsonb(p)::text FROM public.products p WHERE id=?", String.class, id));
    }

    private ProductLookupResult find(String sku) {
        return lookup.lookup(Intent.PRODUCT_INFO, simple(List.of(), List.of(sku)));
    }

    private List<JsonNode> publicRows(String sku) throws Exception {
        return items(page("GET", PUBLIC + "?q=" + encode(sku), null));
    }

    private JsonNode publicProduct(String sku) throws Exception {
        var rows = publicRows(sku);
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private JsonNode postProduct(String auth, String sku, String name) throws Exception {
        var result = send("POST", PATH, auth, createBody(sku, name));
        assertThat(result.statusCode()).isEqualTo(201);
        assertThat(result.headers().firstValue("Cache-Control")).contains("no-store");
        var body = json.readTree(result.body());
        assertThat(result.headers().firstValue("Location")).contains(PATH + "/" + id(body));
        return body;
    }

    private JsonNode patch(String auth, UUID id, String data) throws Exception {
        var result = send("PATCH", PATH + "/" + id, auth, data);
        assertThat(result.statusCode()).isEqualTo(200);
        return json.readTree(result.body());
    }

    private JsonNode page(String method, String path, String auth) throws Exception {
        var result = send(method, path, auth, null);
        assertThat(result.statusCode()).isEqualTo(200);
        return json.readTree(result.body());
    }

    private static List<JsonNode> items(JsonNode page) {
        var rows = new ArrayList<JsonNode>();
        page.path("products").forEach(rows::add);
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

    private String createBody(String sku, String name) {
        return json.createObjectNode().put("sku", sku).put("name", name).toString();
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
