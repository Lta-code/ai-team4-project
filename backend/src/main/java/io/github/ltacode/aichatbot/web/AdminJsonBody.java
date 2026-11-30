package io.github.ltacode.aichatbot.web;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

/** Strict UTF-8 object transport shared by Admin write endpoints. */
public final class AdminJsonBody {
    private final ObjectReader json;
    private final int maxBytes;

    public AdminJsonBody(ObjectMapper mapper, int maxBytes) {
        this.maxBytes = maxBytes;
        this.json = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    public JsonNode read(HttpServletRequest request) {
        if (request.getQueryString() != null && !request.getQueryString().isEmpty()) {
            throw new InvalidBody();
        }
        try (var stream = request.getInputStream()) {
            byte[] bytes = stream.readNBytes(maxBytes + 1);
            if (bytes.length == 0 || bytes.length > maxBytes) {
                throw new InvalidBody();
            }
            var type = request.getContentType() == null ? null : MediaType.parseMediaType(request.getContentType());
            if (type == null || !MediaType.APPLICATION_JSON.equalsTypeAndSubtype(type)
                    || (type.getCharset() != null && !StandardCharsets.UTF_8.equals(type.getCharset()))) {
                throw new UnsupportedType();
            }
            var body = json.readTree(new InputStreamReader(new ByteArrayInputStream(bytes),
                    StandardCharsets.UTF_8.newDecoder()));
            if (body == null || !body.isObject() || body.isEmpty()) {
                throw new InvalidBody();
            }
            return body;
        } catch (InvalidMediaTypeException failure) {
            throw new UnsupportedType();
        } catch (IOException failure) {
            throw new InvalidBody();
        }
    }

    public static final class InvalidBody extends RuntimeException { }
    public static final class UnsupportedType extends RuntimeException { }
}
