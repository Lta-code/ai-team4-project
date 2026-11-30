package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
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
class StaffReplyController {
    private static final Logger LOG = LoggerFactory.getLogger(StaffReplyController.class);
    private static final int MAX_BODY_BYTES = 65_536;
    private final StaffReplyService replies;
    private final ObjectReader json;

    StaffReplyController(StaffReplyService replies, ObjectMapper mapper) {
        this.replies = replies;
        this.json = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    @PostMapping(path = "/api/v1/staff/conversations/{conversationId}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> send(@PathVariable String conversationId, @AuthenticationPrincipal StaffPrincipal principal,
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

        CustomerMessageRequest input;
        try (var stream = request.getInputStream()) {
            byte[] bytes = stream.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length == 0 || bytes.length > MAX_BODY_BYTES) {
                return invalid(requestId);
            }
            if (request.getContentType() == null
                    || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(request.getContentType()))) {
                return unsupported(requestId);
            }
            JsonNode body = json.readTree(new InputStreamReader(new ByteArrayInputStream(bytes),
                    StandardCharsets.UTF_8.newDecoder()));
            if (body == null || !body.isObject() || body.size() != 2 || !body.path("clientMessageId").isTextual()
                    || !body.path("content").isTextual()) {
                return invalid(requestId);
            }
            input = new CustomerMessageRequest(ApiResponses.canonicalUuid(body.path("clientMessageId").asText()),
                    body.path("content").asText());
        } catch (InvalidMediaTypeException failure) {
            return unsupported(requestId);
        } catch (IOException | IllegalArgumentException failure) {
            return invalid(requestId);
        }

        try {
            var result = sendWithRecovery(id, principal, input);
            return ApiResponses.response(result.created() ? HttpStatus.CREATED : HttpStatus.OK, requestId).body(result.message());
        } catch (StaffReplyService.Rejected failure) {
            return switch (failure.reason) {
                case UNAUTHENTICATED -> unauthorized(requestId);
                case FORBIDDEN -> error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập", requestId);
                case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy conversation", requestId);
                case CLOSED -> error(HttpStatus.CONFLICT, "CONVERSATION_CLOSED", "Conversation đã đóng", requestId);
                case CONFLICT -> error(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "clientMessageId đã được sử dụng", requestId);
            };
        } catch (RuntimeException failure) {
            if (unavailableOrUnknown(failure)) {
                LOG.warn("Staff reply unavailable or commit unconfirmed requestId={}", requestId);
                return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                        "Dịch vụ tạm thời không khả dụng", requestId);
            }
            LOG.warn("Staff reply failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể lưu tin nhắn", requestId);
        }
    }

    private StaffReplyService.Result sendWithRecovery(UUID id, StaffPrincipal principal, CustomerMessageRequest input) {
        try {
            return replies.send(id, principal, input);
        } catch (RuntimeException failure) {
            if (unavailableOrUnknown(failure) || !duplicateKey(failure)) {
                throw failure;
            }
            // The send has rolled back. Revalidate access and read the winning row without inserting.
            return replies.recoverReplay(id, principal, input);
        }
    }

    private static boolean duplicateKey(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && "23505".equals(violation.getSQLState())
                    && "uq_messages_conversation_client".equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean unavailableOrUnknown(RuntimeException failure) {
        boolean confirmedRollback = false;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                String state = sql.getSQLState();
                if (state.startsWith("08") || state.startsWith("40") || state.startsWith("57") || "55P03".equals(state)) {
                    return true;
                }
                confirmedRollback |= state.startsWith("23");
            }
            confirmedRollback |= cause instanceof DataIntegrityViolationException || cause instanceof UnexpectedRollbackException;
        }
        return !confirmedRollback && (failure instanceof TransactionException
                || failure instanceof DataAccessResourceFailureException || failure instanceof TransientDataAccessException);
    }

    private static ResponseEntity<?> unauthorized(UUID requestId) {
        var result = error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Thông tin xác thực không hợp lệ", requestId);
        return ApiResponses.response(HttpStatus.UNAUTHORIZED, requestId)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"staff\"").body(result.getBody());
    }

    private static ResponseEntity<?> invalid(UUID requestId) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Nội dung hoặc clientMessageId không hợp lệ", requestId);
    }

    private static ResponseEntity<?> unsupported(UUID requestId) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Body phải là application/json", requestId);
    }
}
