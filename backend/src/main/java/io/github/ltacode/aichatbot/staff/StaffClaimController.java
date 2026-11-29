package io.github.ltacode.aichatbot.staff;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
class StaffClaimController {
    private static final Logger LOG = LoggerFactory.getLogger(StaffClaimController.class);
    private static final int MAX_BODY_BYTES = 1024;
    private final StaffClaimService claims;
    private final ObjectReader json;

    StaffClaimController(StaffClaimService claims, ObjectMapper mapper) {
        this.claims = claims;
        this.json = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    @PostMapping(path = "/api/v1/staff/conversations/{conversationId}/claim", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> claim(@PathVariable String conversationId, @AuthenticationPrincipal StaffPrincipal principal,
                            HttpServletRequest request) {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) {
            return invalid(ApiResponses.requestId(null));
        }
        if (principal == null) {
            return unauthorized(requestId);
        }
        UUID id = ApiResponses.canonicalUuid(conversationId);
        if (id == null || request.getQueryString() != null && !request.getQueryString().isEmpty()) {
            return invalid(requestId);
        }
        HttpStatus bodyError = validateBody(request);
        if (bodyError != null) {
            return bodyError == HttpStatus.BAD_REQUEST ? invalid(requestId)
                    : error(bodyError, "UNSUPPORTED_MEDIA_TYPE", "Body phải là application/json", requestId);
        }

        try {
            var result = claims.claim(id, principal);
            return switch (result.outcome()) {
                case CLAIMED -> ApiResponses.response(HttpStatus.OK, requestId).body(result.claim());
                case UNAUTHENTICATED -> unauthorized(requestId);
                case FORBIDDEN -> error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập", requestId);
                case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy conversation", requestId);
                case CONFLICT -> error(HttpStatus.CONFLICT, "CLAIM_CONFLICT", "Không thể nhận hội thoại", requestId);
            };
        } catch (RuntimeException failure) {
            if (unavailableOrUnknown(failure)) {
                LOG.warn("Staff claim unavailable or commit unconfirmed requestId={}", requestId);
                return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                        "Dịch vụ tạm thời không khả dụng", requestId);
            }
            LOG.warn("Staff claim failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể nhận hội thoại", requestId);
        }
    }

    private HttpStatus validateBody(HttpServletRequest request) {
        try (var input = request.getInputStream()) {
            byte[] bytes = input.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                return HttpStatus.BAD_REQUEST;
            }
            if (bytes.length == 0) {
                return null;
            }
            if (request.getContentType() == null
                    || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(request.getContentType()))) {
                return HttpStatus.UNSUPPORTED_MEDIA_TYPE;
            }
            JsonNode body = json.readTree(new InputStreamReader(new ByteArrayInputStream(bytes),
                    StandardCharsets.UTF_8.newDecoder()));
            return body != null && body.isObject() && body.isEmpty() ? null : HttpStatus.BAD_REQUEST;
        } catch (InvalidMediaTypeException failure) {
            return HttpStatus.UNSUPPORTED_MEDIA_TYPE;
        } catch (IOException failure) {
            return HttpStatus.BAD_REQUEST;
        }
    }

    private static boolean unavailableOrUnknown(RuntimeException failure) {
        boolean confirmedRollback = false;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                String state = sql.getSQLState();
                if (state.startsWith("08") || state.startsWith("40") || state.startsWith("57")
                        || "55P03".equals(state)) {
                    return true;
                }
                confirmedRollback |= state.startsWith("23");
            }
            confirmedRollback |= cause instanceof DataIntegrityViolationException || cause instanceof UnexpectedRollbackException;
        }
        return !confirmedRollback && (failure instanceof TransactionException
                || failure instanceof DataAccessResourceFailureException || failure instanceof TransientDataAccessException);
    }

    private static ResponseEntity<?> invalid(UUID requestId) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Yêu cầu nhận hội thoại không hợp lệ", requestId);
    }

    private static ResponseEntity<?> unauthorized(UUID requestId) {
        var response = error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Thông tin xác thực không hợp lệ", requestId);
        return ApiResponses.response(HttpStatus.UNAUTHORIZED, requestId)
                .header(HttpHeaders.WWW_AUTHENTICATE, StaffSecurityConfiguration.CHALLENGE).body(response.getBody());
    }
}
