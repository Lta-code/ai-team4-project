package io.github.ltacode.aichatbot.customer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.staff.UnifiedStaffLogin;
import io.github.ltacode.aichatbot.web.AdminJsonBody;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("(local | test) & !migration")
public class CustomerAuthController {
    public static final String COOKIE = "atelier_customer";
    private static final Logger LOG = LoggerFactory.getLogger(CustomerAuthController.class);
    private final CustomerAuthService service;
    private final UnifiedStaffLogin staff;
    private final AdminJsonBody bodies;
    private final Set<String> origins;
    private final Semaphore hashing = new Semaphore(4);
    private final Map<String, Window> throttle = new HashMap<>();

    public CustomerAuthController(CustomerAuthService service, UnifiedStaffLogin staff, ObjectMapper json,
            @Value("${chatbot.customer.allowed-origins:http://127.0.0.1:5173,http://localhost:5173,http://127.0.0.1:8080,http://localhost:8080}") String allowedOrigins) {
        this.service=service; this.staff=staff; bodies=new AdminJsonBody(json,8192); origins=Set.copyOf(Arrays.asList(allowedOrigins.split(",")));
    }

    @PostMapping("/api/v1/auth/unified-login")
    public ResponseEntity<?> unifiedLogin(HttpServletRequest request) {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Yêu cầu không hợp lệ.", UUID.randomUUID());
        if (!trustedMutation(request)) return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Nguồn yêu cầu không hợp lệ.", requestId);
        String previousStaff = UnifiedStaffLogin.previousToken(request);
        if (request.getHeader(HttpHeaders.AUTHORIZATION) != null && previousStaff == null)
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Yêu cầu không hợp lệ.", requestId);
        boolean permit = false;
        try {
            JsonNode body = bodies.read(request);
            if (body.size() != 2 || !body.path("identifier").isTextual() || !body.path("password").isTextual())
                throw new AdminJsonBody.InvalidBody();
            String identifier = CustomerAuthService.canonical(body.path("identifier").textValue());
            if (identifier.isBlank() || identifier.length() > 255) throw new AdminJsonBody.InvalidBody();
            if (!admit(request.getRemoteAddr(), identifier) || !(permit = hashing.tryAcquire()))
                return rateLimited(requestId, 60);

            String password = body.path("password").textValue();
            String previousCustomer = cookie(request);
            var kind = service.identifierKind(identifier);
            if (kind == CustomerAuthService.IdentifierKind.COLLISION) {
                LOG.warn("Ambiguous login identifier rejected requestId={}", requestId);
                return rejectedCredentials(requestId);
            }
            var response = ApiResponses.response(HttpStatus.OK, requestId);
            if (kind == CustomerAuthService.IdentifierKind.INTERNAL) {
                var issued = staff.login(request.getRemoteAddr(), identifier, password, previousStaff,
                        () -> service.revoke(previousCustomer));
                clearAccountFailures(identifier);
                if (previousCustomer != null) response.header(HttpHeaders.SET_COOKIE, sessionCookie("", 0, request));
                return response.body(issued);
            }

            var issued = service.login(identifier, password, previousCustomer);
            staff.revoke(previousStaff);
            clearAccountFailures(identifier);
            return response.header(HttpHeaders.SET_COOKIE, sessionCookie(issued.token(), CustomerAuthService.TTL_SECONDS, request))
                    .body(Map.of("role", "CUSTOMER", "customer", issued.login().account(), "expiresAt", issued.login().expiresAt()));
        } catch (CustomerAuthService.BadCredentials | UnifiedStaffLogin.Rejected rejected) {
            return rejectedCredentials(requestId);
        } catch (UnifiedStaffLogin.Limited limited) {
            return rateLimited(requestId, limited.retryAfterSeconds);
        } catch (AdminJsonBody.UnsupportedType invalid) {
            return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Yêu cầu cần dùng application/json.", requestId);
        } catch (AdminJsonBody.InvalidBody invalid) {
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Bạn kiểm tra lại các trường thông tin nhé.", requestId);
        } catch (DataAccessException | TransactionException | UnifiedStaffLogin.Unavailable unavailable) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tài khoản tạm thời gián đoạn. Bạn thử lại sau nhé.", requestId);
        } finally {
            if (permit) hashing.release();
        }
    }

    @RequestMapping(path="/api/v1/customer/auth/{action:register|login|logout|me|attach-guest}", method={RequestMethod.GET,RequestMethod.POST})
    public ResponseEntity<?> handle(HttpServletRequest request, @org.springframework.web.bind.annotation.PathVariable String action) {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        if (requestId == null) return error(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","Yêu cầu không hợp lệ.",UUID.randomUUID());
        boolean me = action.equals("me");
        if (!(me ? request.getMethod().equals("GET") : request.getMethod().equals("POST")))
            return error(HttpStatus.METHOD_NOT_ALLOWED,"METHOD_NOT_ALLOWED","Phương thức không được hỗ trợ.",requestId);
        if (request.getQueryString()!=null && !request.getQueryString().isEmpty()) return error(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","Endpoint không nhận query parameter.",requestId);
        if (!me && !trustedMutation(request))
            return error(HttpStatus.FORBIDDEN,"FORBIDDEN","Nguồn yêu cầu không hợp lệ.",requestId);
        boolean permit = false;
        try {
            if (me) {
                var login=service.resolve(cookie(request));
                return login==null ? error(HttpStatus.UNAUTHORIZED,"UNAUTHENTICATED","Bạn vui lòng đăng nhập lại nhé.",requestId)
                        : ApiResponses.response(HttpStatus.OK,requestId).body(Map.of("customer",login.account(),"expiresAt",login.expiresAt()));
            }
            if (action.equals("logout")) {
                requireEmpty(request);
                service.revoke(cookie(request));
                return ApiResponses.response(HttpStatus.OK,requestId).header(HttpHeaders.SET_COOKIE,sessionCookie("",0,request))
                        .body(Map.of("loggedOut",true));
            }
            if (action.equals("attach-guest")) {
                requireEmpty(request);
                var login=service.resolve(cookie(request));
                if (login==null) throw new CustomerAuthService.BadCredentials();
                String authorization=request.getHeader(HttpHeaders.AUTHORIZATION);
                if (authorization==null || !authorization.matches("Guest [A-Za-z0-9_-]{43}")) throw new CustomerAuthService.GuestNotOwned();
                service.attach(login,authorization.substring(6));
                return ApiResponses.response(HttpStatus.OK,requestId).body(Map.of("attached",true,"customerId",login.account().id()));
            }
            JsonNode body=bodies.read(request);
            Set<String> fields=action.equals("register") ? Set.of("fullName","username","email","password","confirmPassword") : Set.of("identifier","password");
            if (body.size()!=fields.size() || !fields.stream().allMatch(key->body.path(key).isTextual())) throw new AdminJsonBody.InvalidBody();
            String identifier=CustomerAuthService.canonical(body.path(action.equals("register")?"username":"identifier").asText());
            if (!admit(request.getRemoteAddr(),identifier) || !(permit=hashing.tryAcquire()))
                return ApiResponses.response(HttpStatus.TOO_MANY_REQUESTS,requestId).header("Retry-After","60")
                        .body(new ApiResponses.ApiError("RATE_LIMITED","Bạn thử lại sau ít phút nhé.",requestId,Map.of()));
            if (action.equals("register")) {
                var account=service.register(body.path("fullName").asText(),body.path("username").asText(),body.path("email").asText(),body.path("password").asText(),body.path("confirmPassword").asText());
                return ApiResponses.response(HttpStatus.CREATED,requestId).body(account);
            }
            var issued=service.login(body.path("identifier").asText(),body.path("password").asText(),cookie(request));
            clearAccountFailures(identifier);
            return ApiResponses.response(HttpStatus.OK,requestId).header(HttpHeaders.SET_COOKIE,sessionCookie(issued.token(),CustomerAuthService.TTL_SECONDS,request))
                    .body(Map.of("customer",issued.login().account(),"expiresAt",issued.login().expiresAt()));
        } catch (CustomerAuthService.Invalid invalid) {
            return ApiResponses.response(HttpStatus.BAD_REQUEST,requestId).body(new ApiResponses.ApiError("VALIDATION_ERROR",invalid.getMessage(),requestId,Map.of(invalid.field,invalid.getMessage())));
        } catch (CustomerAuthService.DuplicateAccount duplicate) {
            return error(HttpStatus.CONFLICT,"CONFLICT","Tên tài khoản hoặc email đã được sử dụng. Bạn kiểm tra lại nhé.",requestId);
        } catch (CustomerAuthService.BadCredentials invalid) {
            return error(HttpStatus.UNAUTHORIZED,"UNAUTHENTICATED","Thông tin đăng nhập chưa đúng hoặc tài khoản không khả dụng.",requestId);
        } catch (CustomerAuthService.GuestNotOwned denied) {
            return error(HttpStatus.FORBIDDEN,"FORBIDDEN","Không thể liên kết phiên tư vấn này với tài khoản.",requestId);
        } catch (AdminJsonBody.UnsupportedType invalid) {
            return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE,"UNSUPPORTED_MEDIA_TYPE","Yêu cầu cần dùng application/json.",requestId);
        } catch (AdminJsonBody.InvalidBody | java.io.IOException invalid) {
            return error(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","Bạn kiểm tra lại các trường thông tin nhé.",requestId);
        } catch (DataAccessException | TransactionException unavailable) {
            return error(HttpStatus.SERVICE_UNAVAILABLE,"SERVICE_UNAVAILABLE","Dịch vụ tài khoản tạm thời gián đoạn. Bạn thử lại sau nhé.",requestId);
        } finally { if (permit) hashing.release(); }
    }

    private boolean trustedMutation(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        return "1".equals(request.getHeader("X-Customer-Request"))
                && !"cross-site".equals(request.getHeader("Sec-Fetch-Site"))
                && (origin == null || origins.contains(origin));
    }

    private static ResponseEntity<?> rejectedCredentials(UUID requestId) {
        return error(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED", "Thông tin đăng nhập không hợp lệ.", requestId);
    }

    private static ResponseEntity<?> rateLimited(UUID requestId, long retryAfter) {
        return ApiResponses.response(HttpStatus.TOO_MANY_REQUESTS, requestId)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter))
                .body(new ApiResponses.ApiError("RATE_LIMITED", "Bạn thử lại sau ít phút nhé.", requestId, Map.of()));
    }

    private synchronized boolean admit(String peer,String identifier) {
        long now=System.currentTimeMillis();
        throttle.values().removeIf(w->w.end()<now);
        if (throttle.size()>4096) return false;
        return increment("ip:"+peer,100,now) && increment("id:"+CustomerAuthService.digest(identifier),12,now);
    }
    private boolean increment(String key,int limit,long now) {
        var window=throttle.getOrDefault(key,new Window(now+300000,0));
        if (window.count()>=limit) return false;
        throttle.put(key,new Window(window.end(),window.count()+1)); return true;
    }
    private synchronized void clearAccountFailures(String identifier) { throttle.remove("id:"+CustomerAuthService.digest(identifier)); }
    private record Window(long end,int count) { }
    private static void requireEmpty(HttpServletRequest request) throws java.io.IOException {
        byte[] bytes=request.getInputStream().readNBytes(1025);
        String value=new String(bytes,java.nio.charset.StandardCharsets.UTF_8).strip();
        if (bytes.length>1024 || !(value.isEmpty() || value.matches("\\{\\s*}"))) throw new AdminJsonBody.InvalidBody();
    }
    public static String cookie(HttpServletRequest request) {
        var cookies=request.getCookies();
        if (cookies==null) return null;
        var matches=Arrays.stream(cookies).filter(c->COOKIE.equals(c.getName())).toList();
        return matches.size()==1 ? matches.getFirst().getValue() : null;
    }
    public static String cookieHeader(String header) {
        if (header==null || header.length()>8192) return null;
        var values=Arrays.stream(header.split(";")).map(String::strip).filter(s->s.startsWith(COOKIE+"=")).toList();
        return values.size()==1 ? values.getFirst().substring(COOKIE.length()+1) : null;
    }
    private static String sessionCookie(String token,long age,HttpServletRequest request) {
        return ResponseCookie.from(COOKIE,token).httpOnly(true).secure(request.isSecure()).sameSite("Strict").path("/").maxAge(age).build().toString();
    }
    private static ResponseEntity<?> error(HttpStatus status,String code,String message,UUID id) { return ApiResponses.error(status,code,message,id); }
}
