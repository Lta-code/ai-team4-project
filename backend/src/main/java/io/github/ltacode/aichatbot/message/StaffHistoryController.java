package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.web.ApiResponses;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.TransactionException;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
public class StaffHistoryController {
    private static final Logger LOG = LoggerFactory.getLogger(StaffHistoryController.class);
    private final MessageHistoryService history;

    public StaffHistoryController(MessageHistoryService history) {
        this.history = history;
    }

    @GetMapping(path = "/api/v1/staff/conversations/{conversationId}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> read(@PathVariable String conversationId, @AuthenticationPrincipal StaffPrincipal principal,
                                 @RequestHeader(name = ApiResponses.REQUEST_ID, required = false) String requestIdHeader,
                                 @RequestParam MultiValueMap<String, String> query) {
        UUID requestId = ApiResponses.requestId(requestIdHeader);
        if (requestId == null) return invalid(UUID.randomUUID());
        UUID id = ApiResponses.canonicalUuid(conversationId);
        if (id == null) return invalid(requestId);
        long after;
        int size;
        try {
            if (query.entrySet().stream().anyMatch(entry -> entry.getValue().size() != 1
                    || !("afterSeq".equals(entry.getKey()) || "pageSize".equals(entry.getKey())))) {
                return invalid(requestId);
            }
            String cursor = query.getFirst("afterSeq") == null ? "0" : query.getFirst("afterSeq");
            String pageSize = query.getFirst("pageSize") == null ? "50" : query.getFirst("pageSize");
            if (!cursor.matches("0|[1-9][0-9]{0,18}") || !pageSize.matches("[0-9]+")) return invalid(requestId);
            after = Long.parseLong(cursor);
            size = Integer.parseInt(pageSize);
            if (size < 1 || size > MessageHistoryService.MAX_PAGE_SIZE) return invalid(requestId);
        } catch (NumberFormatException failure) {
            return invalid(requestId);
        }
        try {
            return ApiResponses.response(HttpStatus.OK, requestId).body(history.readStaff(id, principal, after, size));
        } catch (MessageHistoryService.StaffHistoryForbidden failure) {
            return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền đọc lịch sử hội thoại", requestId);
        } catch (DataAccessException | TransactionException failure) {
            LOG.warn("Staff history unavailable requestId={}", requestId);
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
        } catch (RuntimeException failure) {
            LOG.warn("Staff history failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể đọc lịch sử hội thoại", requestId);
        }
    }

    private ResponseEntity<?> invalid(UUID requestId) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Tham số phân trang không hợp lệ", requestId);
    }
}
