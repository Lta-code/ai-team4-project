package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.ltacode.aichatbot.product.AdminProductRepository.Field;
import io.github.ltacode.aichatbot.slot.CatalogVocabulary;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Category;
import io.github.ltacode.aichatbot.slot.VndPrice;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.staff.StaffRole;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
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
class AdminProductController {
    static final String PATH = "/api/v1/admin/products";
    private static final int MAX_BODY_BYTES = 8192;
    private static final int MAX_ATTRIBUTE_BYTES = 1024;
    private static final Logger LOG = LoggerFactory.getLogger(AdminProductController.class);
    private static final Set<String> QUERY_PARAMETERS = Set.of("q", "category", "isActive", "page", "pageSize");
    private static final Set<String> CATEGORIES = Arrays.stream(Category.values()).map(Category::catalogValue)
            .collect(Collectors.toUnmodifiableSet());
    private static final Pattern SKU = Pattern.compile("RT-(?:DT|LT|PC|TB|MH|PK)-[0-9]{3}", Pattern.CASE_INSENSITIVE);
    private static final Pattern EDGE_SPACES = Pattern.compile("^\\p{IsWhite_Space}+|\\p{IsWhite_Space}+$");
    private static final Pattern INTEGER = Pattern.compile("[0-9]+");
    private static final Pattern MONEY = Pattern.compile("(?:0|[1-9][0-9]{0,9})\\.[0-9]{2}");
    private static final BigDecimal MAX_INT = BigDecimal.valueOf(Integer.MAX_VALUE);

    private final AdminProductService products;
    private final ObjectReader json;

    AdminProductController(AdminProductService products, ObjectMapper mapper) {
        this.products = products;
        this.json = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> list(@AuthenticationPrincipal StaffPrincipal principal, HttpServletRequest request,
                           @RequestParam MultiValueMap<String, String> query) {
        return respond(principal, request, HttpStatus.OK, () -> {
            if (query.entrySet().stream().anyMatch(entry -> entry.getValue().size() != 1
                    || !QUERY_PARAMETERS.contains(entry.getKey()))) {
                throw new InvalidInput();
            }
            String search = query.getFirst("q");
            if (search != null && (!validText(search, 255) || trim(search).isEmpty())) {
                throw new InvalidInput();
            }
            String category = query.getFirst("category");
            return products.list(search, category == null ? null : category(category), active(query.getFirst("isActive")),
                    integer(query.getFirst("page"), 0, 0, ProductCatalogService.MAX_PAGE),
                    integer(query.getFirst("pageSize"), ProductCatalogService.DEFAULT_PAGE_SIZE, 1,
                            ProductCatalogService.MAX_PAGE_SIZE));
        });
    }

    @PostMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> create(@AuthenticationPrincipal StaffPrincipal principal, HttpServletRequest request) {
        return respond(principal, request, HttpStatus.CREATED, () -> {
            var body = readBody(request);
            String sku = trim(text(body.path("sku")));
            if (!SKU.matcher(sku).matches() || !body.has("name")) {
                throw new InvalidInput();
            }
            return products.create(principal, sku.toUpperCase(Locale.ROOT), fields(body, true));
        });
    }

    @PatchMapping(path = PATH + "/{productId}", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> patch(@AuthenticationPrincipal StaffPrincipal principal, HttpServletRequest request,
                            @PathVariable String productId) {
        return respond(principal, request, HttpStatus.OK, () -> {
            UUID id = ApiResponses.canonicalUuid(productId);
            if (id == null) {
                throw new InvalidInput();
            }
            return products.patch(principal, id, fields(readBody(request), false));
        });
    }

    private ResponseEntity<?> respond(StaffPrincipal principal, HttpServletRequest request,
                                      HttpStatus status, Supplier<?> operation) {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) {
            return invalid(ApiResponses.requestId(null));
        }
        if (principal == null) {
            return unauthorized(requestId);
        }
        if (principal.role() != StaffRole.ADMIN) {
            return forbidden(requestId);
        }
        try {
            var result = operation.get();
            var response = ApiResponses.response(status, requestId);
            if (status == HttpStatus.CREATED && result instanceof AdminProductService.AdminProduct product) {
                response.location(URI.create(PATH + "/" + product.id()));
            }
            return response.body(result);
        } catch (InvalidInput failure) {
            return invalid(requestId);
        } catch (InvalidMediaTypeException | UnsupportedType failure) {
            return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Body phải là application/json UTF-8", requestId);
        } catch (AdminProductService.Rejected failure) {
            return switch (failure.reason) {
                case UNAUTHENTICATED -> unauthorized(requestId);
                case FORBIDDEN -> forbidden(requestId);
                case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy sản phẩm", requestId);
                case DUPLICATE_SKU -> error(HttpStatus.CONFLICT, "DUPLICATE_SKU", "SKU đã tồn tại", requestId);
            };
        } catch (RuntimeException failure) {
            if (unavailable(failure)) {
                LOG.warn("Admin catalog unavailable or commit unconfirmed requestId={}", requestId);
                return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
            }
            LOG.warn("Admin catalog operation failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể xử lý sản phẩm", requestId);
        }
    }

    private JsonNode readBody(HttpServletRequest request) {
        if (request.getQueryString() != null && !request.getQueryString().isEmpty()) {
            throw new InvalidInput();
        }
        try (var stream = request.getInputStream()) {
            byte[] bytes = stream.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length == 0 || bytes.length > MAX_BODY_BYTES) {
                throw new InvalidInput();
            }
            var type = request.getContentType() == null ? null : MediaType.parseMediaType(request.getContentType());
            if (type == null || !MediaType.APPLICATION_JSON.equalsTypeAndSubtype(type)
                    || (type.getCharset() != null && !StandardCharsets.UTF_8.equals(type.getCharset()))) {
                throw new UnsupportedType();
            }
            var body = json.readTree(new InputStreamReader(new ByteArrayInputStream(bytes),
                    StandardCharsets.UTF_8.newDecoder()));
            if (body == null || !body.isObject() || body.isEmpty()) {
                throw new InvalidInput();
            }
            return body;
        } catch (IOException failure) {
            throw new InvalidInput();
        }
    }

    private static EnumMap<Field, Object> fields(JsonNode body, boolean create) {
        var result = new EnumMap<Field, Object>(Field.class);
        var entries = body.fields();
        while (entries.hasNext()) {
            var entry = entries.next();
            var value = entry.getValue();
            switch (entry.getKey()) {
                case "sku" -> {
                    if (!create) {
                        throw new InvalidInput();
                    }
                }
                case "name" -> result.put(Field.NAME, name(value));
                case "category" -> result.put(Field.CATEGORY, value.isNull() ? null : category(text(value)));
                case "price" -> result.put(Field.PRICE, value.isNull() ? null : price(value));
                case "stockQty" -> result.put(Field.STOCK_QTY, value.isNull() ? null : stock(value));
                case "attributes" -> result.put(Field.ATTRIBUTES, attributes(value));
                case "isActive" -> {
                    if (!value.isBoolean()) {
                        throw new InvalidInput();
                    }
                    result.put(Field.ACTIVE, value.booleanValue());
                }
                default -> throw new InvalidInput();
            }
        }
        return result;
    }

    private static String attributes(JsonNode attributes) {
        if (!attributes.isObject() || attributes.size() > 4) {
            throw new InvalidInput();
        }
        var validated = JsonNodeFactory.instance.objectNode();
        var entries = attributes.fields();
        while (entries.hasNext()) {
            var entry = entries.next();
            String key = entry.getKey();
            JsonNode value = entry.getValue();
            switch (key) {
                case "accessory_type", "connection" -> {
                    String fact = text(value);
                    if (!("connection".equals(key) ? CatalogVocabulary.supportsConnection(fact)
                            : CatalogVocabulary.supportsAccessoryType(fact))) {
                        throw new InvalidInput();
                    }
                    validated.put(key, fact);
                }
                case "ram_gb", "storage_gb" -> validated.put(key, positiveInteger(value));
                default -> throw new InvalidInput();
            }
        }
        if (attributes.toString().getBytes(StandardCharsets.UTF_8).length > MAX_ATTRIBUTE_BYTES) {
            throw new InvalidInput();
        }
        return validated.toString();
    }

    private static int positiveInteger(JsonNode value) {
        if (!value.isNumber()) {
            throw new InvalidInput();
        }
        BigDecimal number = value.decimalValue();
        if (number.compareTo(BigDecimal.ONE) < 0 || number.compareTo(MAX_INT) > 0) {
            throw new InvalidInput();
        }
        try {
            return number.intValueExact();
        } catch (ArithmeticException failure) {
            throw new InvalidInput();
        }
    }

    private static String name(JsonNode node) {
        String name = Normalizer.normalize(trim(text(node)), Normalizer.Form.NFC);
        if (!validText(name, 255) || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new InvalidInput();
        }
        return name;
    }

    private static String category(String value) {
        String category = trim(value);
        if (!CATEGORIES.contains(category)) {
            throw new InvalidInput();
        }
        return category;
    }

    private static BigDecimal price(JsonNode node) {
        String value = text(node);
        if (!MONEY.matcher(value).matches()) {
            throw new InvalidInput();
        }
        return VndPrice.exactVnd(new BigDecimal(value));
    }

    private static int stock(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToInt() || node.intValue() < 0) {
            throw new InvalidInput();
        }
        return node.intValue();
    }

    private static String text(JsonNode node) {
        if (!node.isTextual()) {
            throw new InvalidInput();
        }
        return node.textValue();
    }

    private static boolean validText(String value, int max) {
        return !value.isEmpty() && value.length() <= 2 * max && value.codePointCount(0, value.length()) <= max
                && value.codePoints().noneMatch(cp -> cp == 0 || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    private static String trim(String value) {
        return EDGE_SPACES.matcher(value).replaceAll("");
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

    private static int integer(String value, int fallback, int min, int max) {
        if (value == null) {
            return fallback;
        }
        if (!INTEGER.matcher(value).matches()) {
            throw new InvalidInput();
        }
        try {
            int number = Integer.parseInt(value);
            if (number >= min && number <= max) {
                return number;
            }
        } catch (NumberFormatException failure) {
            throw new InvalidInput();
        }
        throw new InvalidInput();
    }

    private static boolean unavailable(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                String state = sql.getSQLState();
                if (state.startsWith("08") || state.startsWith("40") || state.startsWith("57") || state.equals("55P03")) {
                    return true;
                }
                if (state.startsWith("23")) {
                    return false;
                }
            }
            if (cause instanceof DataAccessResourceFailureException || cause instanceof QueryTimeoutException) {
                return true;
            }
        }
        return error instanceof TransactionException;
    }

    private static ResponseEntity<?> unauthorized(UUID id) {
        return ApiResponses.response(HttpStatus.UNAUTHORIZED, id).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"staff\"")
                .body(new ApiResponses.ApiError("UNAUTHENTICATED", "Thông tin xác thực không hợp lệ", id, java.util.Map.of()));
    }

    private static ResponseEntity<?> forbidden(UUID id) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập", id);
    }

    private static ResponseEntity<?> invalid(UUID id) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu sản phẩm không hợp lệ", id);
    }

    private static final class InvalidInput extends RuntimeException { }
    private static final class UnsupportedType extends RuntimeException { }
}
