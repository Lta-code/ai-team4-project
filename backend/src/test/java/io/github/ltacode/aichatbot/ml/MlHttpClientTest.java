package io.github.ltacode.aichatbot.ml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.ltacode.aichatbot.ml.MlIntegrationException.Kind.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class MlHttpClientTest {
    @Test
    void rejectsConflictingVersionAliases() {
        reply.set(exchange -> respond(exchange, 200, "application/json",
                VALID.replace("\"modelVersion\":\"fixture-v1\"", "\"modelVersion\":\"fixture-v1\",\"Model_version\":\"other\"")));
        assertThatThrownBy(() -> client.analyze(TEXT)).isInstanceOf(MlIntegrationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"modelVersion", "model_version", "Model_version"})
    void acceptsRealPhoBertVersionAndPreservesDecisionPrecision(String key) {
        reply.set(exchange -> respond(exchange, 200, "application/json", """
                {"intent":"PRODUCT_RECOMMENDATION","confidence":0.9975520968437195,"%s":"phobert-joint-v1",
                 "entities":[{"type":"PRODUCT","text":"áo thun đen"}],"filters":{"size":"L","price_max":299999}}
                """.formatted(key)));
        var result = client.analyze("Tìm áo thun đen size L dưới 300k");
        assertThat(result.modelVersion()).isEqualTo("phobert-joint-v1");
        assertThat(result.confidence()).isEqualByComparingTo("0.9975520968437195");
        assertThat(result.entities()).containsExactly(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "áo thun đen"));
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TEXT = "  Chào shop, iPhone 17 màu đen 🎧\n";
    private static final String VALID = """
            {"intent":"GREETING","confidence":0.91,"modelVersion":"fixture-v1","entities":[]}
            """;

    private final AtomicReference<HttpHandler> reply = new AtomicReference<>();
    private final AtomicReference<CapturedRequest> request = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer server;
    private MlHttpClient client;

    @BeforeEach
    void startLoopbackMock() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/analyze", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                var headers = exchange.getRequestHeaders();
                request.set(new CapturedRequest(exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                        headers.getFirst("Content-Type"), headers.getFirst("Accept"), headers.getFirst("Authorization"),
                        headers.getFirst("Cookie"), headers.getFirst("X-Request-ID"), exchange.getRequestBody().readAllBytes()));
                reply.get().handle(exchange);
            }
        });
        reply.set(exchange -> respond(exchange, 200, "application/json", VALID));
        server.start();
        client = client(origin(server), Duration.ofSeconds(3));
    }

    @AfterEach
    void stopLoopbackMock() {
        client.close();
        server.stop(0);
    }

    @Test
    void sendsOnlyTextAndReturnsTheRepositoryContractFixture() throws Exception {
        JsonNode fixture = fixture("analyze-success.json");
        String input = fixture.at("/request/body/text").asText();
        reply.set(exchange -> respond(exchange, 200, "application/json; charset=UTF-8", fixture.at("/response/body").toString()));

        MlAnalysis analysis = client.analyze(input);

        assertThat(calls.get()).isEqualTo(1);
        CapturedRequest outbound = request.get();
        assertThat(outbound.method()).isEqualTo("POST");
        assertThat(outbound.path()).isEqualTo("/v1/analyze");
        assertThat(outbound.contentType()).isEqualTo("application/json");
        assertThat(outbound.accept()).isEqualTo("application/json");
        assertThat(outbound.authorization()).isNull();
        assertThat(outbound.cookie()).isNull();
        assertThat(outbound.requestId()).isNull();
        assertThat(MAPPER.readTree(outbound.body())).isEqualTo(fixture.at("/request/body"));
        assertThat(analysis.intent()).isEqualTo(MlAnalysis.Intent.PRODUCT_COMPARISON);
        assertThat(analysis.confidence()).isEqualByComparingTo("0.91");
        assertThat(analysis.modelVersion()).isEqualTo("phobert-demo-fixture-1");
        assertThat(analysis.entities()).containsExactly(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "iPhone 17"),
                new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "Galaxy S26 Ultra"),
                new MlAnalysis.Entity(MlAnalysis.EntityType.COLOR, "đen"));
        assertThat(analysis.toString()).doesNotContain("iPhone", "Galaxy", "phobert-demo-fixture-1");
        assertThat(analysis.entities().getFirst().toString()).doesNotContain("iPhone");
    }

    @Test
    void acceptsEmptyEntitiesFromTheRepositoryFixture() throws Exception {
        JsonNode fixture = fixture("analyze-empty-entities.json");
        reply.set(exchange -> respond(exchange, 200, "application/json", fixture.at("/response/body").toString()));
        assertThat(client.analyze(fixture.at("/request/body/text").asText()).entities()).isEmpty();
    }

    @Test
    void preservesDecodedUnicodeWhitespaceAndRepeatedEntitiesWhileIgnoringAdditiveFields() throws Exception {
        String repeated = """
                {"intent":"PRODUCT_INFO","confidence":1,"modelVersion":"v","entities":[
                  {"type":"PRODUCT","text":"iPhone 17","score":0.8},{"type":"COLOR","text":"đen"},
                  {"type":"PRODUCT","text":"iPhone 17"}],"processingMs":1}
                """;
        reply.set(exchange -> respond(exchange, 200, "application/json", repeated));
        var result = client.analyze(TEXT);
        assertThat(MAPPER.readTree(request.get().body()).path("text").asText()).isEqualTo(TEXT);
        assertThat(result.confidence()).isEqualByComparingTo("1");
        assertThat(result.entities()).extracting(MlAnalysis.Entity::text).containsExactly("iPhone 17", "đen", "iPhone 17");
        assertThatThrownBy(() -> result.entities().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @EnumSource(MlAnalysis.Intent.class)
    void acceptsAllWireIntentsIncludingFallbackWithZeroConfidence(MlAnalysis.Intent intent) {
        String body = VALID.replace("GREETING", intent.name()).replace("0.91", "0")
                .replace("fixture-v1", "😀".repeat(40));
        reply.set(exchange -> respond(exchange, 200, "application/json", body));
        var result = client.analyze(TEXT);
        assertThat(result.intent()).isEqualTo(intent);
        assertThat(result.confidence()).isEqualByComparingTo("0");
        assertThat(result.modelVersion()).isEqualTo("😀".repeat(40));
    }

    @Test
    void acceptsExactlyFourThousandScalarsAndNeverSendsInvalidInput() throws Exception {
        for (String invalid : new String[] {null, "", " \t\u0085", "\u0000", "\uD800", "😀".repeat(4_001)}) {
            assertFailure(() -> client.analyze(invalid), INVALID_REQUEST, null);
        }
        assertThat(calls.get()).isZero();
        String valid = "😀".repeat(4_000);
        client.analyze(valid);
        assertThat(calls.get()).isEqualTo(1);
        assertThat(MAPPER.readTree(request.get().body()).path("text").asText()).isEqualTo(valid);
    }

    @ParameterizedTest
    @MethodSource("invalidPredictions")
    void rejectsInvalidPredictionsWithoutFallingBack(String body) {
        reply.set(exchange -> respond(exchange, 200, "application/json", body));
        assertFailure(() -> client.analyze(TEXT), INVALID_PREDICTION, 200);
    }

    static Stream<String> invalidPredictions() {
        return Stream.of("[]", "null", "12",
                VALID.replace("\"intent\":\"GREETING\",", ""), VALID.replace("\"GREETING\"", "null"),
                VALID.replace("GREETING", ""), VALID.replace("GREETING", "PRODUCT_SEARCH"),
                VALID.replace("GREETING", "UNRECOGNIZED"), VALID.replace("GREETING", "greeting"),
                VALID.replace("\"confidence\":0.91,", ""), VALID.replace("0.91", "null"),
                VALID.replace("0.91", "\"0.91\""), VALID.replace("0.91", "1.00000000000000000001"),
                VALID.replace("0.91", "-0.00000001"), VALID.replace("0.91", "1e309"),
                VALID.replace("\"modelVersion\":\"fixture-v1\",", ""), VALID.replace("\"fixture-v1\"", "null"),
                VALID.replace("fixture-v1", " "), VALID.replace("fixture-v1", "active"), VALID.replace("fixture-v1", "x".repeat(41)),
                VALID.replace(",\"entities\":[]", ""), VALID.replace("[]", "{}"), VALID.replace("[]", "null"),
                VALID.replace("[]", "[null]"), VALID.replace("[]", "[{\"type\":\"PRICE\",\"text\":\"đen\"}]"),
                VALID.replace("[]", "[{\"type\":\"COLOR\"}]"), VALID.replace("[]", "[{\"type\":\"PRODUCT\",\"text\":\"not in input\"}]"));
    }

    @Test
    void rejectsInvalidLabelFromTheRepositoryFixture() throws Exception {
        JsonNode fixture = fixture("analyze-invalid-label.json");
        reply.set(exchange -> respond(exchange, 200, "application/json", fixture.at("/response/body").toString()));
        assertFailure(() -> client.analyze(fixture.at("/request/body/text").asText()), INVALID_PREDICTION, 200);
    }

    @Test
    void rejectsMalformedJsonDuplicateKeysNonFiniteNumbersAndInvalidUtf8() {
        for (String body : new String[] {"{", VALID + "{}", VALID.replace("0.91", "NaN"), VALID.replace("0.91", "Infinity"),
                VALID.replace("\"confidence\":0.91", "\"confidence\":0.5,\"confidence\":0.91")}) {
            reply.set(exchange -> respond(exchange, 200, "application/json", body));
            assertFailure(() -> client.analyze(TEXT), MALFORMED_JSON, 200);
        }
        reply.set(exchange -> respond(exchange, 200, "application/json", new byte[] {(byte) 0xC0, (byte) 0xAF}));
        assertFailure(() -> client.analyze(TEXT), MALFORMED_JSON, 200);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 404, 422, 429, 500, 503})
    void classifiesHttpErrorsOnceWithoutExposingTheResponseBody(int status) {
        reply.set(exchange -> respond(exchange, status, "text/plain", "private remote detail"));
        assertFailure(() -> client.analyze(TEXT), status < 500 ? HTTP_CLIENT_ERROR : HTTP_SERVER_ERROR, status);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void treatsUnexpectedMediaTypeAndEmptyBodyAsProtocolFailures() {
        reply.set(exchange -> respond(exchange, 200, "text/plain", VALID));
        assertFailure(() -> client.analyze(TEXT), UNEXPECTED_HTTP_RESPONSE, 200);
        reply.set(exchange -> respond(exchange, 200, "application/json; charset=ISO-8859-1", VALID));
        assertFailure(() -> client.analyze(TEXT), UNEXPECTED_HTTP_RESPONSE, 200);
        reply.set(exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            respond(exchange, 200, null, VALID);
        });
        assertFailure(() -> client.analyze(TEXT), UNEXPECTED_HTTP_RESPONSE, 200);
        reply.set(exchange -> respond(exchange, 200, "application/json", ""));
        assertFailure(() -> client.analyze(TEXT), UNEXPECTED_HTTP_RESPONSE, 200);
        reply.set(exchange -> respond(exchange, 204, "application/json", ""));
        assertFailure(() -> client.analyze(TEXT), UNEXPECTED_HTTP_RESPONSE, 204);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void boundsOversizedBodiesWithOrWithoutContentLength(boolean chunked) {
        byte[] bytes = "x".repeat(MlHttpClient.MAX_RESPONSE_BYTES + 1).getBytes(UTF_8);
        reply.set(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, chunked ? 0 : bytes.length);
            exchange.getResponseBody().write(bytes);
        });
        assertFailure(() -> client.analyze(TEXT), UNEXPECTED_HTTP_RESPONSE, 200);
    }

    @Test
    void neverFollowsARedirectToAnotherOrigin() throws IOException {
        var other = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger otherCalls = new AtomicInteger();
        other.createContext("/redirect", exchange -> {
            try (exchange) {
                otherCalls.incrementAndGet();
                respond(exchange, 200, "application/json", VALID);
            }
        });
        other.start();
        try {
            reply.set(exchange -> {
                exchange.getResponseHeaders().set("Location", origin(other) + "/redirect");
                respond(exchange, 307, null, "");
            });
            assertFailure(() -> client.analyze("http://127.0.0.1/ignored-customer-url"), UNEXPECTED_HTTP_RESPONSE, 307);
            assertThat(calls.get()).isEqualTo(1);
            assertThat(otherCalls.get()).isZero();
        } finally {
            other.stop(0);
        }
    }

    @Test
    void connectionRefusalRemainsATransportError() throws IOException {
        int port;
        try (var bound = new ServerSocket()) {
            bound.bind(new InetSocketAddress("127.0.0.1", 0));
            port = bound.getLocalPort();
        }
        try (var unavailable = client("http://127.0.0.1:" + port, Duration.ofSeconds(3))) {
            assertFailure(() -> unavailable.analyze(TEXT), CONNECTION_FAILURE, null);
        }
    }

    @Test
    void doesNotResendThePostWhenTheServerDisconnectsBeforeResponding() {
        reply.set(HttpExchange::close);
        assertFailure(() -> client.analyze(TEXT), CONNECTION_FAILURE, null);
        assertThat(calls.get()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void responseDeadlineAppliesBeforeHeadersAndDuringTheResponseBody(boolean sendPartialBody) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        reply.set(exchange -> {
            if (sendPartialBody) {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write('{');
                exchange.getResponseBody().flush();
            }
            entered.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
            }
        });
        try (var timeoutClient = client(origin(server), Duration.ofMillis(700));
             var executor = Executors.newSingleThreadExecutor()) {
            var result = executor.submit(() -> timeoutClient.analyze(TEXT));
            assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> result.get(3, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(MlIntegrationException.class)
                    .satisfies(failure -> assertThat(((MlIntegrationException) failure.getCause()).kind()).isEqualTo(RESPONSE_TIMEOUT));
            assertThat(calls.get()).isEqualTo(1);
        } finally {
            release.countDown();
        }
    }

    private static void assertFailure(Runnable call, MlIntegrationException.Kind kind, Integer status) {
        var failure = catchThrowableOfType(call::run, MlIntegrationException.class);
        assertThat(failure).isNotNull().hasNoCause();
        assertThat(failure.kind()).isEqualTo(kind);
        assertThat(failure.httpStatus()).isEqualTo(status);
        assertThat(failure.getMessage()).doesNotContain("private remote detail", TEXT, "127.0.0.1");
    }

    private static JsonNode fixture(String name) throws IOException {
        Path path = Path.of("docs/backend/examples/ml", name);
        return MAPPER.readTree(Files.readAllBytes(Files.exists(path) ? path : Path.of("..").resolve(path)));
    }

    private static String origin(HttpServer mock) {
        return "http://127.0.0.1:" + mock.getAddress().getPort();
    }

    private static MlHttpClient client(String base, Duration deadline) {
        return new MlHttpClient(new MlClientConfiguration.Settings(base, Duration.ofMillis(300), deadline), MAPPER);
    }

    private static void respond(HttpExchange exchange, int status, String type, String body) throws IOException {
        respond(exchange, status, type, body.getBytes(UTF_8));
    }

    private static void respond(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        if (type != null) {
            exchange.getResponseHeaders().set("Content-Type", type);
        }
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length != 0) {
            exchange.getResponseBody().write(body);
        }
    }

    private record CapturedRequest(String method, String path, String contentType, String accept,
                                   String authorization, String cookie, String requestId, byte[] body) { }
}
