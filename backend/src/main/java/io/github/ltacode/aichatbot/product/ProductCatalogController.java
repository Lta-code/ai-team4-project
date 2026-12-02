package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.product.ProductCatalogService.Filters;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Category;
import io.github.ltacode.aichatbot.web.ApiResponses;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.error;

@RestController
@Profile("(local | test) & !migration")
class ProductCatalogController {
    static final String PATH = "/api/v1/products";
    private static final Logger LOG = LoggerFactory.getLogger(ProductCatalogController.class);
    private static final Set<String> PARAMETERS = Set.of("q", "category", "minPrice", "maxPrice", "page", "pageSize");
    private static final Set<String> CATEGORIES = Arrays.stream(Category.values()).map(Category::catalogValue)
            .collect(Collectors.toSet());
    static { CATEGORIES.addAll(ProductCatalogService.FASHION_CATEGORIES); }
    private static final Pattern EDGE_SPACES = Pattern.compile("(?U)^\\s+|\\s+$");
    private static final Pattern UNSIGNED_INTEGER = Pattern.compile("[0-9]+");
    private static final Pattern MONEY = Pattern.compile("(?:0|[1-9][0-9]{0,9})\\.[0-9]{2}");
    private static final int MAX_SEARCH_LENGTH = 255;

    private final ProductCatalogService catalog;

    ProductCatalogController(ProductCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> list(@RequestHeader(name = ApiResponses.REQUEST_ID, required = false) String requestIdHeader,
                           @RequestParam MultiValueMap<String, String> query) {
        var requestId = ApiResponses.requestId(requestIdHeader);
        if (requestId == null) {
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "X-Request-ID phải là UUID hợp lệ",
                    ApiResponses.requestId(null));
        }
        Filters filters;
        int page;
        int pageSize;
        try {
            if (query.entrySet().stream().anyMatch(entry -> entry.getValue().size() != 1
                    || !PARAMETERS.contains(entry.getKey()))) {
                throw new IllegalArgumentException("Invalid catalog parameters");
            }
            filters = filters(query);
            page = integer(query.getFirst("page"), 0, 0, ProductCatalogService.MAX_PAGE);
            pageSize = integer(query.getFirst("pageSize"), ProductCatalogService.DEFAULT_PAGE_SIZE,
                    1, ProductCatalogService.MAX_PAGE_SIZE);
        } catch (IllegalArgumentException failure) {
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Tham số catalog không hợp lệ", requestId);
        }
        try {
            return ApiResponses.response(HttpStatus.OK, requestId).body(catalog.list(filters, page, pageSize));
        } catch (DataAccessException | TransactionException failure) {
            LOG.warn("Product catalog unavailable requestId={}", requestId);
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
        } catch (RuntimeException failure) {
            LOG.warn("Product catalog read failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể đọc catalog", requestId);
        }
    }

    private static Filters filters(MultiValueMap<String, String> query) {
        String q = query.getFirst("q");
        if (q != null && (q.length() > 2 * MAX_SEARCH_LENGTH || q.codePointCount(0, q.length()) > MAX_SEARCH_LENGTH
                || q.codePoints().anyMatch(cp -> cp == 0 || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE))
                || EDGE_SPACES.matcher(q).replaceAll("").isEmpty())) {
            throw new IllegalArgumentException("Invalid catalog search");
        }
        String category = query.getFirst("category");
        if (category != null) {
            category = EDGE_SPACES.matcher(category).replaceAll("");
            if (!CATEGORIES.contains(category)) {
                throw new IllegalArgumentException("Invalid catalog category");
            }
        }
        var minPrice = money(query.getFirst("minPrice"));
        var maxPrice = money(query.getFirst("maxPrice"));
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("Invalid catalog price range");
        }
        return new Filters(q, category, minPrice, maxPrice);
    }

    private static int integer(String value, int defaultValue, int min, int max) {
        if (value == null) {
            return defaultValue;
        }
        if (!UNSIGNED_INTEGER.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid catalog pagination");
        }
        int parsed = Integer.parseInt(value);
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException("Catalog page out of range");
        }
        return parsed;
    }

    private static BigDecimal money(String value) {
        if (value == null) {
            return null;
        }
        if (!MONEY.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid catalog price");
        }
        return new BigDecimal(value);
    }
}
