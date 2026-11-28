package io.github.ltacode.aichatbot.web;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

public final class ApiResponses {
    public static final String REQUEST_ID = "X-Request-ID";
    public static final String REQUEST_ID_ATTRIBUTE = "io.github.ltacode.aichatbot.requestId";

    private ApiResponses() { }

    public static UUID requestId(String value) {
        return value == null ? UUID.randomUUID() : canonicalUuid(value);
    }

    public static UUID canonicalUuid(String value) {
        if (value == null || value.length() != 36) {
            return null;
        }
        try {
            UUID uuid = UUID.fromString(value);
            return uuid.toString().equals(value) ? uuid : null;
        } catch (IllegalArgumentException failure) {
            return null;
        }
    }

    public static ResponseEntity.BodyBuilder response(HttpStatus status, UUID requestId) {
        return ResponseEntity.status(status).header(REQUEST_ID, requestId.toString()).cacheControl(CacheControl.noStore());
    }

    public static ResponseEntity<ApiError> error(HttpStatus status, String code, String message, UUID requestId) {
        return response(status, requestId).body(new ApiError(code, message, requestId, Map.of()));
    }

    public record ApiError(String code, String message, UUID requestId, Map<String, String> details) { }
}
