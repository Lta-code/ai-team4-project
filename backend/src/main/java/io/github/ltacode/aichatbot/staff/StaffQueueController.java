package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.web.ApiResponses;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.TransactionException;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
class StaffQueueController {
    static final String PATH = "/api/v1/staff/queue";
    private static final Pattern UNSIGNED_INTEGER = Pattern.compile("[0-9]+");
    private static final Logger LOG = LoggerFactory.getLogger(StaffQueueController.class);

    private final StaffQueueService queue;

    StaffQueueController(StaffQueueService queue) {
        this.queue = queue;
    }

    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> list(@AuthenticationPrincipal StaffPrincipal principal,
                           @RequestHeader(name = ApiResponses.REQUEST_ID, required = false) String requestIdHeader,
                           @RequestParam MultiValueMap<String, String> query) {
        if (principal == null) {
            throw new AccessDeniedException("Staff principal required");
        }
        var requestId = ApiResponses.requestId(requestIdHeader);
        if (requestId == null) {
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "X-Request-ID phải là UUID hợp lệ",
                    ApiResponses.requestId(null));
        }
        try {
            if (query.entrySet().stream().anyMatch(entry -> entry.getValue().size() != 1
                    || !("page".equals(entry.getKey()) || "pageSize".equals(entry.getKey())))) {
                throw new IllegalArgumentException("Invalid queue parameters");
            }
            int page = parse(query.getFirst("page"), 0);
            int pageSize = parse(query.getFirst("pageSize"), StaffQueueService.DEFAULT_PAGE_SIZE);
            return ApiResponses.response(HttpStatus.OK, requestId).body(queue.list(page, pageSize));
        } catch (IllegalArgumentException failure) {
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Tham số phân trang không hợp lệ", requestId);
        } catch (DataAccessException | TransactionException failure) {
            LOG.warn("Staff queue unavailable requestId={}", requestId);
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
        } catch (RuntimeException failure) {
            LOG.warn("Staff queue read failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể đọc hàng chờ", requestId);
        }
    }

    private static int parse(String value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (!UNSIGNED_INTEGER.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid queue page value");
        }
        return Integer.parseInt(value);
    }
}
