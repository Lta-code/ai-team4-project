package io.github.ltacode.aichatbot.handoff;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
public class GuestHandoffController {
    private static final Logger LOG = LoggerFactory.getLogger(GuestHandoffController.class);
    private static final int MAX_BODY_BYTES = 1024;
    private final InternalHandoffService handoffs;
    private final ObjectReader strictJson;

    public GuestHandoffController(InternalHandoffService handoffs, ObjectMapper mapper) {
        this.handoffs = handoffs;
        this.strictJson = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    @PostMapping(path = "/api/v1/conversations/{conversationId}/handoff", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> request(@PathVariable UUID conversationId,
            @RequestAttribute(GuestPrincipal.REQUEST_ATTRIBUTE) GuestPrincipal principal,
            @RequestAttribute(ApiResponses.REQUEST_ID_ATTRIBUTE) UUID requestId,
            HttpServletRequest request) {
        if (request.getQueryString() != null && !request.getQueryString().isEmpty()) {
            return invalidRequest(requestId);
        }
        try (var input = request.getInputStream()) {
            byte[] bytes = input.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                return invalidRequest(requestId);
            }
            if (bytes.length != 0) {
                if (request.getContentType() == null
                        || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(request.getContentType()))) {
                    return unsupportedMediaType(requestId);
                }
                JsonNode body = strictJson.readTree(new InputStreamReader(new ByteArrayInputStream(bytes),
                        StandardCharsets.UTF_8.newDecoder()));
                if (body == null || !body.isObject() || !body.isEmpty()) {
                    return invalidRequest(requestId);
                }
            }
        } catch (InvalidMediaTypeException failure) {
            return unsupportedMediaType(requestId);
        } catch (IOException failure) {
            return invalidRequest(requestId);
        }

        try {
            // Success is emitted after the transactional proxy returns from commit or an
            // authorized no-op.
            return switch (handoffs.requestGuest(conversationId, principal)) {
                case ACCEPTED -> ApiResponses.response(HttpStatus.ACCEPTED, requestId)
                        .body(new HandoffResponse(ConversationStatus.WAITING_AGENT));
                case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy conversation", requestId);
                case INVALID_TRANSITION -> error(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                        "Trạng thái hội thoại không cho phép yêu cầu hỗ trợ", requestId);
                case CLOSED -> error(HttpStatus.CONFLICT, "CONVERSATION_CLOSED", "Conversation đã đóng", requestId);
            };
        } catch (RuntimeException failure) {
            if (unavailableOrCommitUnknown(failure)) {
                LOG.warn("Guest handoff service unavailable or commit unconfirmed requestId={}", requestId);
                return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                        "Dịch vụ tạm thời không khả dụng", requestId);
            }
            LOG.warn("Guest handoff did not complete requestId={}", requestId, failure);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể xử lý yêu cầu hỗ trợ",
                    requestId);
        }
    }

    private static boolean unavailableOrCommitUnknown(RuntimeException failure) {
        boolean confirmedRollback = false;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state != null && (state.startsWith("08") || "40003".equals(state))) {
                    return true;
                }
                confirmedRollback |= state != null && state.startsWith("23");
            }
            confirmedRollback |= cause instanceof DataIntegrityViolationException
                    || cause instanceof UnexpectedRollbackException;
        }
        return !confirmedRollback && (failure instanceof TransactionException
                || failure instanceof DataAccessResourceFailureException
                || failure instanceof TransientDataAccessException);
    }

    private static ResponseEntity<?> invalidRequest(UUID requestId) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Yêu cầu hỗ trợ không hợp lệ", requestId);
    }

    private static ResponseEntity<?> unsupportedMediaType(UUID requestId) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Body phải là application/json",
                requestId);
    }

    record HandoffResponse(ConversationStatus status) {
    }
}
