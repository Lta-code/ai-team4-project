package io.github.ltacode.aichatbot.faq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.faq.AdminFaqRepository.Fields;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.staff.StaffRole;
import io.github.ltacode.aichatbot.text.CustomerText;
import io.github.ltacode.aichatbot.web.AdminJsonBody;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.postgresql.util.PSQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.TransactionException;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
class AdminFaqController {
    static final String PATH = "/api/v1/admin/faqs";
    private static final Logger LOG = LoggerFactory.getLogger(AdminFaqController.class);
    private static final String ACTIVE_PAIR_INDEX = "uq_faqs_active_intent_subtopic";
    private static final Set<String> FILTERS = Set.of("q", "intentCode", "subtopic", "isActive", "page", "pageSize");
    private static final Set<String> FIELDS = Set.of("intentCode", "subtopic", "question", "answerTemplate", "isActive");
    private static final Pattern SUBTOPIC = Pattern.compile("[A-Z0-9]+(?:_[A-Z0-9]+)*", Pattern.CASE_INSENSITIVE);
    private static final Pattern EDGE_SPACE = Pattern.compile("^\\p{IsWhite_Space}+|\\p{IsWhite_Space}+$");
    private static final Pattern UNSIGNED = Pattern.compile("[0-9]+");

    private final AdminFaqService faqs;
    private final AdminJsonBody json;

    AdminFaqController(AdminFaqService faqs, ObjectMapper mapper) {
        this.faqs = faqs;
        json = new AdminJsonBody(mapper, 32_768);
    }

    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> list(@AuthenticationPrincipal StaffPrincipal principal, HttpServletRequest request,
                           @RequestParam MultiValueMap<String, String> filters) {
        return respond(principal, request, HttpStatus.OK, () -> {
            if (filters.entrySet().stream().anyMatch(e -> !FILTERS.contains(e.getKey()) || e.getValue().size() != 1)) {
                throw new InvalidInput();
            }
            String q = filters.getFirst("q");
            if (q != null && (!CustomerText.valid(q) || q.codePointCount(0, q.length()) > 255)) {
                throw new InvalidInput();
            }
            return faqs.list(q == null ? null : trim(q), intent(filters.getFirst("intentCode")),
                    subtopic(filters.getFirst("subtopic")), active(filters.getFirst("isActive")),
                    number(filters.getFirst("page"), 0, 0, AdminFaqService.MAX_PAGE),
                    number(filters.getFirst("pageSize"), AdminFaqService.DEFAULT_PAGE_SIZE, 1, AdminFaqService.MAX_PAGE_SIZE));
        });
    }

    @PostMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> create(@AuthenticationPrincipal StaffPrincipal principal, HttpServletRequest request) {
        return respond(principal, request, HttpStatus.CREATED, () -> faqs.create(principal, fields(json.read(request), true)));
    }

    @PatchMapping(path = PATH + "/{faqId}", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> patch(@AuthenticationPrincipal StaffPrincipal principal, HttpServletRequest request,
                            @PathVariable String faqId) {
        return respond(principal, request, HttpStatus.OK, () -> {
            UUID id = ApiResponses.canonicalUuid(faqId);
            if (id == null) {
                throw new InvalidInput();
            }
            return faqs.patch(principal, id, fields(json.read(request), false));
        });
    }

    private ResponseEntity<?> respond(StaffPrincipal principal, HttpServletRequest request, HttpStatus status,
                                      Supplier<?> operation) {
        UUID id = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (id == null) {
            return invalid(ApiResponses.requestId(null));
        }
        if (principal == null) {
            return unauthorized(id);
        }
        if (principal.role() != StaffRole.ADMIN) {
            return forbidden(id);
        }
        try {
            var result = operation.get();
            var response = ApiResponses.response(status, id);
            if (status == HttpStatus.CREATED && result instanceof AdminFaqService.AdminFaq faq) {
                response.location(URI.create(PATH + "/" + faq.id()));
            }
            return response.body(result);
        } catch (InvalidInput | AdminJsonBody.InvalidBody failure) {
            return invalid(id);
        } catch (AdminJsonBody.UnsupportedType failure) {
            return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                    "Body phải là application/json UTF-8", id);
        } catch (AdminFaqService.Rejected failure) {
            return switch (failure.reason) {
                case UNAUTHENTICATED -> unauthorized(id);
                case FORBIDDEN -> forbidden(id);
                case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy FAQ", id);
            };
        } catch (RuntimeException failure) {
            return persistenceError(failure, id);
        }
    }

    private static ResponseEntity<?> persistenceError(RuntimeException failure, UUID id) {
        boolean unavailable = failure instanceof TransactionException;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                String state = sql.getSQLState();
                if ("23505".equals(state) && sql instanceof PSQLException pg && pg.getServerErrorMessage() != null
                        && ACTIVE_PAIR_INDEX.equals(pg.getServerErrorMessage().getConstraint())) {
                    return error(HttpStatus.CONFLICT, "FAQ_ACTIVE_CONFLICT", "Đã có FAQ active với intent và subtopic này", id);
                }
                if (state.startsWith("23")) {
                    unavailable = false;
                    break;
                }
                if (state.startsWith("08") || state.startsWith("40") || state.startsWith("57") || state.equals("55P03")) {
                    unavailable = true;
                }
            }
            unavailable |= cause instanceof DataAccessResourceFailureException || cause instanceof QueryTimeoutException;
        }
        LOG.warn("Admin FAQ persistence failed requestId={} unavailable={}", id, unavailable);
        return unavailable
                ? error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", id)
                : error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể xử lý FAQ", id);
    }

    private static Fields fields(JsonNode body, boolean create) {
        var entries = body.fields();
        while (entries.hasNext()) {
            var field = entries.next();
            if (!FIELDS.contains(field.getKey()) || field.getValue().isNull()) {
                throw new InvalidInput();
            }
        }
        if (create && !(body.has("intentCode") && body.has("subtopic") && body.has("question") && body.has("answerTemplate"))) {
            throw new InvalidInput();
        }
        Boolean active = null;
        if (body.has("isActive")) {
            if (!body.get("isActive").isBoolean()) {
                throw new InvalidInput();
            }
            active = body.get("isActive").booleanValue();
        } else if (create) {
            active = true;
        }
        String question = text(body, "question");
        if (question != null) {
            question = Normalizer.normalize(trim(question), Normalizer.Form.NFC);
            if (!CustomerText.valid(question) || question.codePointCount(0, question.length()) > 1000
                    || question.codePoints().anyMatch(Character::isISOControl)) {
                throw new InvalidInput();
            }
        }
        String answer = text(body, "answerTemplate");
        if (answer != null && !FaqMatchResult.Evidence.isUsableTemplate(answer)) {
            throw new InvalidInput();
        }
        return new Fields(intent(text(body, "intentCode")), subtopic(text(body, "subtopic")), question, answer, active);
    }

    private static String text(JsonNode body, String field) {
        var value = body.get(field);
        if (value == null) {
            return null;
        }
        if (!value.isTextual()) {
            throw new InvalidInput();
        }
        return value.textValue();
    }

    private static IntentCode intent(String code) {
        if (code == null) {
            return null;
        }
        try {
            return IntentCode.valueOf(code);
        } catch (IllegalArgumentException failure) {
            throw new InvalidInput();
        }
    }

    private static String subtopic(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = trim(value);
        if (trimmed.length() > 80 || !SUBTOPIC.matcher(trimmed).matches()) {
            throw new InvalidInput();
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }

    private static String trim(String value) {
        return EDGE_SPACE.matcher(value).replaceAll("");
    }

    private static Boolean active(String value) {
        if (value == null) {
            return null;
        }
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new InvalidInput();
        };
    }

    private static int number(String value, int fallback, int min, int max) {
        if (value == null) {
            return fallback;
        }
        if (UNSIGNED.matcher(value).matches()) {
            try {
                int n = Integer.parseInt(value);
                if (n >= min && n <= max) {
                    return n;
                }
            } catch (NumberFormatException failure) {
                throw new InvalidInput();
            }
        }
        throw new InvalidInput();
    }

    private static ResponseEntity<?> unauthorized(UUID id) {
        var result = error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Thông tin xác thực không hợp lệ", id);
        return ResponseEntity.status(result.getStatusCode()).headers(result.getHeaders())
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"staff\"").body(result.getBody());
    }

    private static ResponseEntity<?> forbidden(UUID id) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập", id);
    }

    private static ResponseEntity<?> invalid(UUID id) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu FAQ không hợp lệ", id);
    }

    private static final class InvalidInput extends RuntimeException { }
}
