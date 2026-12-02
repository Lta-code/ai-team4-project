package io.github.ltacode.aichatbot.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.ConversationOwnershipService;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.TransactionException;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

public class GuestConversationInterceptor implements HandlerInterceptor {
    private static final String SCHEME = "Guest";
    private static final Pattern AUTHORIZATION = Pattern.compile("(?i:" + SCHEME + ") +([A-Za-z0-9_-]{43})");

    private final GuestAuthenticationService authentication;
    private final ConversationOwnershipService ownership;
    private final ObjectMapper mapper;
    private io.github.ltacode.aichatbot.customer.CustomerAuthService customers;

    public GuestConversationInterceptor(GuestAuthenticationService authentication,
                                        ConversationOwnershipService ownership, ObjectMapper mapper) {
        this.authentication = authentication;
        this.ownership = ownership;
        this.mapper = mapper;
    }

    public GuestConversationInterceptor customerIdentity(io.github.ltacode.aichatbot.customer.CustomerAuthService service) {
        customers=service; return this;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        request.removeAttribute(GuestPrincipal.REQUEST_ATTRIBUTE);
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) {
            return deny(response, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "X-Request-ID phải là UUID hợp lệ", UUID.randomUUID());
        }
        try {
            String token = credential(request);
            if (token == null) {
                return deny(response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Thông tin xác thực Guest không hợp lệ", requestId);
            }
            var result = authentication.authenticate(token);
            if (result.expired()) {
                return deny(response, HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Phiên Guest đã hết hạn", requestId);
            }
            if (result.principal().isEmpty()) {
                return deny(response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Thông tin xác thực Guest không hợp lệ", requestId);
            }

            UUID conversationId = conversationId(request);
            if (conversationId == null) {
                return deny(response, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "conversationId phải là UUID hợp lệ", requestId);
            }
            GuestPrincipal principal = result.principal().orElseThrow();
            if (customers!=null && !customers.mayUseGuest(principal.sessionId(),
                    io.github.ltacode.aichatbot.customer.CustomerAuthController.cookie(request))) {
                return deny(response,HttpStatus.NOT_FOUND,"NOT_FOUND","Không tìm thấy conversation",requestId);
            }
            if (ownership.findOwned(conversationId, principal).isEmpty()) {
                return deny(response, HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy conversation", requestId);
            }
            request.setAttribute(GuestPrincipal.REQUEST_ATTRIBUTE, principal);
            request.setAttribute(ApiResponses.REQUEST_ID_ATTRIBUTE, requestId);
            return true;
        } catch (DataAccessException | TransactionException | IllegalStateException failure) {
            return deny(response, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception failure) {
        request.removeAttribute(GuestPrincipal.REQUEST_ATTRIBUTE);
        request.removeAttribute(ApiResponses.REQUEST_ID_ATTRIBUTE);
    }

    private static String credential(HttpServletRequest request) {
        var fields = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!fields.hasMoreElements()) {
            return null;
        }
        String field = fields.nextElement();
        if (fields.hasMoreElements()) {
            return null;
        }
        var match = AUTHORIZATION.matcher(field);
        return match.matches() ? match.group(1) : null;
    }

    private static UUID conversationId(HttpServletRequest request) {
        if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables
                && variables.get("conversationId") instanceof String id) {
            return ApiResponses.canonicalUuid(id);
        }
        return null;
    }

    private boolean deny(HttpServletResponse response, HttpStatus status, String code, String message, UUID requestId)
            throws IOException {
        var error = ApiResponses.error(status, code, message, requestId);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, SCHEME);
        }
        error.getHeaders().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
        mapper.writeValue(response.getOutputStream(), error.getBody());
        return false;
    }
}
