package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
public class CustomerMessageController {
    private static final Logger log = LoggerFactory.getLogger(CustomerMessageController.class);
    private static final int MAX_BODY_BYTES = 65_536;
    private final CustomerMessageService messages;
    private final ObjectReader strictJson;

    public CustomerMessageController(CustomerMessageService messages, ObjectMapper mapper) {
        this.messages = messages;
        this.strictJson = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    @PostMapping(path = "/api/v1/conversations/{conversationId}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> send(@PathVariable UUID conversationId,
                                  @RequestAttribute(GuestPrincipal.REQUEST_ATTRIBUTE) GuestPrincipal principal,
                                  @RequestAttribute(ApiResponses.REQUEST_ID_ATTRIBUTE) UUID requestId,
                                  HttpServletRequest request) {
        if (request.getQueryString() != null && !request.getQueryString().isEmpty()) {
            return invalidRequest(requestId);
        }
        CustomerMessageRequest input;
        try (var body = new PushbackInputStream(request.getInputStream())) {
            int first = body.read();
            if (first == -1) {
                return invalidRequest(requestId);
            }
            if (request.getContentType() == null
                    || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(request.getContentType()))) {
                return unsupportedMediaType(requestId);
            }
            body.unread(first);
            byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                return invalidRequest(requestId);
            }
            JsonNode json = strictJson.readTree(new InputStreamReader(
                    new ByteArrayInputStream(bytes), StandardCharsets.UTF_8.newDecoder()));
            if (!json.isObject() || json.size() != 2 || !json.path("clientMessageId").isTextual() || !json.path("content").isTextual()) {
                return invalidRequest(requestId);
            }
            input = new CustomerMessageRequest(ApiResponses.canonicalUuid(json.path("clientMessageId").asText()),
                    json.path("content").asText());
        } catch (InvalidMediaTypeException failure) {
            return unsupportedMediaType(requestId);
        } catch (IOException | IllegalArgumentException failure) {
            return invalidRequest(requestId);
        }

        try {
            // The service transaction commits before it returns to the controller.
            var result = sendWithUniqueConflictRecovery(conversationId, principal, input);
            return ApiResponses.response(result.created() ? HttpStatus.CREATED : HttpStatus.OK, requestId).body(result.message());
        } catch (CustomerMessageService.ConversationNotFound failure) {
            return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy conversation", requestId);
        } catch (CustomerMessageService.ConversationClosed failure) {
            return error(HttpStatus.CONFLICT, "CONVERSATION_CLOSED", "Conversation đã đóng", requestId);
        } catch (CustomerMessageService.IdempotencyConflict failure) {
            return idempotencyConflict(requestId);
        } catch (CustomerMessageService.InvalidStoredPayload failure) {
            log.warn("Invalid stored customer message payload metadata requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể xử lý tin nhắn", requestId);
        } catch (CannotCreateTransactionException | TransactionTimedOutException | DataAccessResourceFailureException
                 | TransientDataAccessException failure) {
            log.warn("Customer message temporarily unavailable requestId={}", requestId);
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
        } catch (RuntimeException failure) {
            if (duplicateClientMessage(failure)) {
                return idempotencyConflict(requestId);
            }
            log.warn("Customer message persistence failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể lưu tin nhắn", requestId);
        }
    }

    private CustomerMessageService.SendResult sendWithUniqueConflictRecovery(
            UUID conversationId, GuestPrincipal principal, CustomerMessageRequest input) {
        try {
            return messages.send(conversationId, principal, input);
        } catch (RuntimeException failure) {
            if (!duplicateClientMessage(failure)) {
                throw failure;
            }
            // The failed transaction has rolled back. Recheck ownership and the committed winner once.
            return messages.send(conversationId, principal, input);
        }
    }

    private static boolean duplicateClientMessage(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && "23505".equals(violation.getSQLState())
                    && "uq_messages_conversation_client".equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    private static ResponseEntity<?> invalidRequest(UUID requestId) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Nội dung hoặc clientMessageId không hợp lệ", requestId);
    }

    private static ResponseEntity<?> idempotencyConflict(UUID requestId) {
        return error(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "clientMessageId đã được sử dụng", requestId);
    }

    private static ResponseEntity<?> unsupportedMediaType(UUID requestId) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Body phải là application/json", requestId);
    }
}
