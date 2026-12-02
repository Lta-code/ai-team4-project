package io.github.ltacode.aichatbot.ml;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;

import static io.github.ltacode.aichatbot.ml.MlIntegrationException.Kind.*;

public final class MlHttpClient implements AutoCloseable {
    static final int MAX_RESPONSE_BYTES = 64 * 1024;
    private static final int MAX_TEXT_SCALARS = 4_000;
    private static final int MAX_VERSION_SCALARS = 40;
    private static final Pattern BLANK = Pattern.compile("\\p{IsWhite_Space}*");
    private static final int OK = 200;

    private final URI endpoint;
    private final HttpClient http;
    private final long deadlineNanos;
    private final ObjectReader reader;
    private final ObjectWriter writer;

    MlHttpClient(MlClientConfiguration.Settings settings, ObjectMapper mapper) {
        this.endpoint = settings.endpoint();
        this.deadlineNanos = settings.readTimeout().toNanos();
        this.http = endpoint == null ? null : HttpClient.newBuilder()
                .connectTimeout(settings.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(HttpClient.Builder.NO_PROXY)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        this.writer = mapper.writer().without(SerializationFeature.WRAP_ROOT_VALUE);
        this.reader = mapper.reader()
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .without(JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS.mappedFeature());
    }

    public MlAnalysis analyze(String text) {
        if (!validText(text, MAX_TEXT_SCALARS)) {
            throw new MlIntegrationException(INVALID_REQUEST, null);
        }
        if (endpoint == null) {
            throw new MlIntegrationException(INVALID_CONFIGURATION, null);
        }

        byte[] payload;
        try {
            payload = writer.writeValueAsBytes(new AnalyzeRequest(text));
        } catch (JsonProcessingException failure) {
            throw new MlIntegrationException(INVALID_REQUEST, null);
        }
        var request = HttpRequest.newBuilder(endpoint)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .header("Accept", MediaType.APPLICATION_JSON_VALUE)
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        var exchange = http.sendAsync(request, MlHttpClient::responseSubscriber);
        try {
            return decode(exchange.get(deadlineNanos, TimeUnit.NANOSECONDS).body(), text);
        } catch (TimeoutException failure) {
            exchange.cancel(true);
            throw new MlIntegrationException(RESPONSE_TIMEOUT, null);
        } catch (InterruptedException failure) {
            exchange.cancel(true);
            Thread.currentThread().interrupt();
            throw new MlIntegrationException(INTERRUPTED, null);
        } catch (ExecutionException failure) {
            throw classifyTransport(failure);
        }
    }

    private static HttpResponse.BodySubscriber<byte[]> responseSubscriber(HttpResponse.ResponseInfo response) {
        int status = response.statusCode();
        if (status != OK) {
            var kind = status >= 400 && status < 500 ? HTTP_CLIENT_ERROR
                    : status >= 500 && status < 600 ? HTTP_SERVER_ERROR : UNEXPECTED_HTTP_RESPONSE;
            throw new MlIntegrationException(kind, status);
        }
        var contentTypes = response.headers().allValues("Content-Type");
        try {
            if (contentTypes.size() != 1) {
                throw new MlIntegrationException(UNEXPECTED_HTTP_RESPONSE, status);
            }
            var contentType = MediaType.parseMediaType(contentTypes.getFirst());
            if (!MediaType.APPLICATION_JSON.equalsTypeAndSubtype(contentType)
                    || contentType.getCharset() != null && !StandardCharsets.UTF_8.equals(contentType.getCharset())) {
                throw new MlIntegrationException(UNEXPECTED_HTTP_RESPONSE, status);
            }
        } catch (IllegalArgumentException failure) {
            throw new MlIntegrationException(UNEXPECTED_HTTP_RESPONSE, status);
        }
        if (response.headers().firstValueAsLong("Content-Length").orElse(0) > MAX_RESPONSE_BYTES) {
            throw new MlIntegrationException(UNEXPECTED_HTTP_RESPONSE, status);
        }
        return new BoundedBody();
    }

    private MlAnalysis decode(byte[] bytes, String sourceText) {
        if (bytes.length == 0) {
            throw new MlIntegrationException(UNEXPECTED_HTTP_RESPONSE, OK);
        }
        JsonNode root;
        try {
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            root = reader.readTree(json);
        } catch (CharacterCodingException | JsonProcessingException failure) {
            throw new MlIntegrationException(MALFORMED_JSON, OK);
        }
        if (!root.isObject()) {
            throw new MlIntegrationException(INVALID_PREDICTION, OK);
        }

        MlAnalysis.Intent intent = readEnum(MlAnalysis.Intent.class, stringField(root, "intent"));
        JsonNode score = root.path("confidence");
        if (!score.isNumber()) {
            throw new MlIntegrationException(INVALID_PREDICTION, OK);
        }
        BigDecimal confidence = score.decimalValue();
        String version = modelVersion(root);
        JsonNode wireEntities = root.path("entities");
        if (confidence.signum() < 0 || confidence.compareTo(BigDecimal.ONE) > 0
                || !validText(version, MAX_VERSION_SCALARS) || "active".equals(version) || !wireEntities.isArray()) {
            throw new MlIntegrationException(INVALID_PREDICTION, OK);
        }

        var entities = new ArrayList<MlAnalysis.Entity>(wireEntities.size());
        for (JsonNode node : wireEntities) {
            if (!node.isObject()) {
                throw new MlIntegrationException(INVALID_PREDICTION, OK);
            }
            var type = readEnum(MlAnalysis.EntityType.class, stringField(node, "type"));
            String originalText = stringField(node, "text");
            if (!validText(originalText, MAX_TEXT_SCALARS) || !sourceText.contains(originalText)) {
                throw new MlIntegrationException(INVALID_PREDICTION, OK);
            }
            entities.add(new MlAnalysis.Entity(type, originalText));
        }
        return new MlAnalysis(intent, confidence, version, entities);
    }

    private static String stringField(JsonNode object, String field) {
        JsonNode value = object.path(field);
        return value.isTextual() ? value.textValue() : null;
    }

    private static String modelVersion(JsonNode root) {
        String version = null;
        for (String key : List.of("modelVersion", "model_version", "Model_version")) {
            if (root.has(key)) {
                String value = stringField(root, key);
                if (value == null || version != null && !version.equals(value)) {
                    throw new MlIntegrationException(INVALID_PREDICTION, OK);
                }
                version = value;
            }
        }
        return version;
    }

    private static <E extends Enum<E>> E readEnum(Class<E> type, String value) {
        if (value != null) {
            try {
                return Enum.valueOf(type, value);
            } catch (IllegalArgumentException failure) {
                throw new MlIntegrationException(INVALID_PREDICTION, OK);
            }
        }
        throw new MlIntegrationException(INVALID_PREDICTION, OK);
    }

    private static boolean validText(String value, int scalarLimit) {
        return value != null && value.codePointCount(0, value.length()) <= scalarLimit && !BLANK.matcher(value).matches()
                && value.codePoints().noneMatch(cp -> cp == 0 || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    private static MlIntegrationException classifyTransport(ExecutionException failure) {
        for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof MlIntegrationException safe) {
                return safe;
            }
            if (cause instanceof HttpConnectTimeoutException) {
                return new MlIntegrationException(CONNECTION_TIMEOUT, null);
            }
            if (cause instanceof HttpTimeoutException) {
                return new MlIntegrationException(RESPONSE_TIMEOUT, null);
            }
        }
        return new MlIntegrationException(CONNECTION_FAILURE, null);
    }

    @Override
    public void close() {
        if (http != null) {
            http.shutdownNow();
        }
    }

    private record AnalyzeRequest(String text) {
        @Override public String toString() { return "AnalyzeRequest[redacted]"; }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private int remaining = MAX_RESPONSE_BYTES;
        private Flow.Subscription subscription;

        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }

        @Override
        public void onSubscribe(Flow.Subscription upstream) {
            subscription = upstream;
            delegate.onSubscribe(upstream);
        }

        @Override
        public void onNext(List<ByteBuffer> chunks) {
            for (ByteBuffer chunk : chunks) {
                if (chunk.remaining() > remaining) {
                    delegate.onError(new MlIntegrationException(UNEXPECTED_HTTP_RESPONSE, OK));
                    subscription.cancel();
                    return;
                }
                remaining -= chunk.remaining();
            }
            delegate.onNext(chunks);
        }

        @Override public void onError(Throwable failure) { delegate.onError(failure); }
        @Override public void onComplete() { delegate.onComplete(); }
    }
}
