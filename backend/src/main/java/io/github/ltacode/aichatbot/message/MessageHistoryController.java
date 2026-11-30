package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.web.ApiResponses;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
public class MessageHistoryController {
    private static final Logger log = LoggerFactory.getLogger(MessageHistoryController.class);
    private static final Pattern SEQUENCE = Pattern.compile("0|[1-9][0-9]{0,18}");
    private static final Pattern UNSIGNED_INTEGER = Pattern.compile("[0-9]+");

    private final MessageHistoryService history;

    public MessageHistoryController(MessageHistoryService history) {
        this.history = history;
    }

    @GetMapping(path = "/api/v1/conversations/{conversationId}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> read(@PathVariable UUID conversationId,
                                   @RequestAttribute(GuestPrincipal.REQUEST_ATTRIBUTE) GuestPrincipal principal,
                                   @RequestAttribute(ApiResponses.REQUEST_ID_ATTRIBUTE) UUID requestId,
                                   @RequestParam MultiValueMap<String, String> query) {
        if (query.entrySet().stream().anyMatch(entry -> entry.getValue().size() != 1
                || !("afterSeq".equals(entry.getKey()) || "pageSize".equals(entry.getKey())))) {
            return invalidPagination(requestId);
        }
        String after = query.containsKey("afterSeq") ? query.getFirst("afterSeq") : "0";
        String size = query.containsKey("pageSize") ? query.getFirst("pageSize")
                : Integer.toString(MessageHistoryService.DEFAULT_PAGE_SIZE);
        if (!SEQUENCE.matcher(after).matches() || !UNSIGNED_INTEGER.matcher(size).matches()) {
            return invalidPagination(requestId);
        }

        long afterSeq;
        int pageSize;
        try {
            afterSeq = Long.parseLong(after);
            pageSize = Integer.parseInt(size);
        } catch (NumberFormatException failure) {
            return invalidPagination(requestId);
        }
        if (pageSize < 1 || pageSize > MessageHistoryService.MAX_PAGE_SIZE) {
            return invalidPagination(requestId);
        }

        try {
            var page = history.read(conversationId, principal, afterSeq, pageSize);
            return ApiResponses.response(HttpStatus.OK, requestId).body(page);
        } catch (MessageHistoryService.ConversationNotFound failure) {
            return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy conversation", requestId);
        } catch (DataAccessException | TransactionException failure) {
            log.warn("Message history temporarily unavailable requestId={}", requestId);
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
        } catch (RuntimeException failure) {
            log.warn("Message history failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể đọc lịch sử tin nhắn", requestId);
        }
    }

    private static ResponseEntity<?> invalidPagination(UUID requestId) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Tham số phân trang không hợp lệ", requestId);
    }
}
