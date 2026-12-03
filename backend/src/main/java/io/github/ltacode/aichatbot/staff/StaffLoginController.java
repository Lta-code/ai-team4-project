package io.github.ltacode.aichatbot.staff;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("(local | test) & !migration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
final class StaffLoginController {
    private static final int MAX_BODY = 8192;
    private final StaffAuthentication authentication;
    private final StaffSessions sessions;
    private final StaffLoginThrottle throttle;
    private final ObjectReader reader;

    StaffLoginController(StaffAuthentication authentication, StaffSessions sessions, StaffLoginThrottle throttle,
                         ObjectMapper mapper) {
        this.authentication = authentication;
        this.sessions = sessions;
        this.throttle = throttle;
        this.reader = mapper.reader().with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    @PostMapping(path = "/api/v1/auth/login", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> login(HttpServletRequest request) {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) {
            return validation(UUID.randomUUID());
        }
        if (request.getQueryString() != null || request.getHeader(HttpHeaders.AUTHORIZATION) != null) {
            return validation(requestId);
        }
        try {
            JsonNode body = body(request, false);
            if (body == null || !body.isObject() || body.size() != 2
                    || !body.path("email").isTextual() || !body.path("password").isTextual()) {
                return validation(requestId);
            }
            String email = StaffAuthentication.normalizedEmail(body.path("email").textValue());
            String password = body.path("password").textValue();
            if (email == null || !StaffAuthentication.validPassword(password)) {
                return validation(requestId);
            }
            var admission = throttle.admit(request.getRemoteAddr(), email);
            var attempt = admission.attempt();
            if (attempt == null) {
                return ApiResponses.response(HttpStatus.TOO_MANY_REQUESTS, requestId)
                        .header(HttpHeaders.RETRY_AFTER, Long.toString(admission.retryAfterSeconds()))
                        .body(new ApiResponses.ApiError("RATE_LIMITED", "Vui lòng thử lại sau", requestId, Map.of()));
            }
            try (attempt) {
                StaffPrincipal staff = authentication.verify(email, password);
                if (staff == null) {
                    attempt.rejectCredentials();
                    return ApiResponses.response(HttpStatus.UNAUTHORIZED, requestId)
                            .header(HttpHeaders.WWW_AUTHENTICATE, StaffSecurityConfiguration.CHALLENGE)
                            .body(new ApiResponses.ApiError("AUTHENTICATION_FAILED",
                                    "Thông tin đăng nhập không hợp lệ", requestId, Map.of()));
                }
                StaffSessions.Issued issued = sessions.issue(staff.staffId());
                if (issued == null) {
                    return unavailable(requestId);
                }
                return ApiResponses.response(HttpStatus.OK, requestId).body(new LoginResponse(staff.staffId(),
                        staff.email(), staff.role(), issued.token(), "Bearer", issued.expiresAt()));
            }
        } catch (InvalidBody rejected) {
            return bodyError(rejected.status, requestId);
        } catch (StaffAuthentication.StaffUnavailable failure) {
            return unavailable(requestId);
        } catch (RuntimeException failure) {
            return ApiResponses.error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể đăng nhập", requestId);
        }
    }

    @PostMapping(path = "/api/v1/auth/logout", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> logout(HttpServletRequest request, @AuthenticationPrincipal StaffPrincipal staff) {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) {
            return validation(UUID.randomUUID());
        }
        if (request.getQueryString() != null) {
            return validation(requestId);
        }
        try {
            JsonNode body = body(request, true);
            if (body != null && (!body.isObject() || !body.isEmpty())) {
                return validation(requestId);
            }
            String token = StaffSessions.bearer(request);
            if (staff == null || token == null) {
                return ApiResponses.response(HttpStatus.UNAUTHORIZED, requestId)
                        .header(HttpHeaders.WWW_AUTHENTICATE, StaffSecurityConfiguration.CHALLENGE)
                        .body(new ApiResponses.ApiError("UNAUTHENTICATED", "Thông tin xác thực không hợp lệ", requestId, Map.of()));
            }
            sessions.revoke(token);
            return ApiResponses.response(HttpStatus.OK, requestId).body(Map.of("loggedOut", true));
        } catch (InvalidBody rejected) {
            return bodyError(rejected.status, requestId);
        }
    }

    private JsonNode body(HttpServletRequest request, boolean allowEmpty) {
        if (request.getContentLengthLong() > MAX_BODY) {
            throw new InvalidBody(HttpStatus.PAYLOAD_TOO_LARGE);
        }
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_BODY + 1);
            if (bytes.length > MAX_BODY) {
                throw new InvalidBody(HttpStatus.PAYLOAD_TOO_LARGE);
            }
            if (bytes.length == 0) {
                if (allowEmpty) {
                    return null;
                }
                throw new InvalidBody(HttpStatus.BAD_REQUEST);
            }
            if (request.getContentType() == null
                    || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(request.getContentType()))) {
                throw new InvalidBody(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            }
            return reader.readTree(bytes);
        } catch (IOException failure) {
            throw new InvalidBody(HttpStatus.BAD_REQUEST);
        } catch (IllegalArgumentException invalidMedia) {
            throw new InvalidBody(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
    }

    private static ResponseEntity<?> bodyError(HttpStatus status, UUID requestId) {
        return switch (status) {
            case PAYLOAD_TOO_LARGE -> ApiResponses.error(status, "PAYLOAD_TOO_LARGE", "Yêu cầu vượt giới hạn dung lượng", requestId);
            case UNSUPPORTED_MEDIA_TYPE -> ApiResponses.error(status, "UNSUPPORTED_MEDIA_TYPE", "Body phải là application/json", requestId);
            default -> validation(requestId);
        };
    }

    private static ResponseEntity<ApiResponses.ApiError> validation(UUID requestId) {
        return ApiResponses.error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Yêu cầu không hợp lệ", requestId);
    }

    private static ResponseEntity<ApiResponses.ApiError> unavailable(UUID requestId) {
        return ApiResponses.error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
    }

    @GetMapping(path = "/api/v1/auth/me", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> me(HttpServletRequest request, @AuthenticationPrincipal StaffPrincipal staff) {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) return validation(UUID.randomUUID());
        if (request.getQueryString() != null) return validation(requestId);
        return ApiResponses.response(HttpStatus.OK, requestId)
                .body(Map.of("staffId", staff.staffId(), "email", staff.email(), "role", staff.role()));
    }

    record LoginResponse(UUID staffId, String email, StaffRole role, String accessToken, String tokenType, Instant expiresAt) {
        @Override
        public String toString() {
            return "StaffLoginResponse[staffId=" + staffId + ", expiresAt=" + expiresAt + "]";
        }
    }

    private static final class InvalidBody extends RuntimeException {
        private final HttpStatus status;

        private InvalidBody(HttpStatus status) {
            this.status = status;
        }
    }
}
