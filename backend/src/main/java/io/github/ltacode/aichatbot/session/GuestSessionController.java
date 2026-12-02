package io.github.ltacode.aichatbot.session;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.PushbackInputStream;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static io.github.ltacode.aichatbot.web.ApiResponses.REQUEST_ID;
import static io.github.ltacode.aichatbot.web.ApiResponses.error;
import static io.github.ltacode.aichatbot.web.ApiResponses.requestId;
import static io.github.ltacode.aichatbot.web.ApiResponses.response;

@RestController
@Profile("(local | test) & !migration")
public class GuestSessionController {
    private static final Logger log = LoggerFactory.getLogger(GuestSessionController.class);
    private static final int MAX_BODY_BYTES = 1_024;

    private final GuestSessionService sessions;
    private final JsonFactory json;
    private io.github.ltacode.aichatbot.customer.CustomerAuthService customers;

    public GuestSessionController(GuestSessionService sessions, ObjectMapper mapper) {
        this.sessions = sessions;
        this.json = mapper.getFactory();
    }

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    void customerIdentity(io.github.ltacode.aichatbot.customer.CustomerAuthService customers) { this.customers=customers; }

    @PostMapping(path = "/api/v1/guest-sessions", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> create(HttpServletRequest request) {
        UUID requestId = requestId(request.getHeader(REQUEST_ID));
        if (requestId == null) {
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "X-Request-ID phải là UUID hợp lệ", UUID.randomUUID());
        }
        if (request.getQueryString() != null && !request.getQueryString().isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Endpoint này không nhận query parameter", requestId);
        }

        HttpStatus validationError = bodyError(request);
        if (validationError == HttpStatus.UNSUPPORTED_MEDIA_TYPE) {
            return error(validationError, "UNSUPPORTED_MEDIA_TYPE", "Body phải là application/json", requestId);
        }
        if (validationError != null) {
            return error(validationError, "VALIDATION_ERROR", "Body phải rỗng hoặc là một object JSON rỗng", requestId);
        }

        try {
            // The transactional service proxy commits before returning the response to this controller.
            var login=customers==null ? null : customers.resolve(io.github.ltacode.aichatbot.customer.CustomerAuthController.cookie(request));
            return response(HttpStatus.CREATED, requestId).body(login==null ? sessions.create() : sessions.create(login));
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException
                 | TransientDataAccessResourceException failure) {
            log.warn("Guest session unavailable requestId={}", requestId);
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng", requestId);
        } catch (RuntimeException failure) {
            log.warn("Guest session creation failed requestId={}", requestId);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Không thể khởi tạo phiên chat", requestId);
        }
    }

    private HttpStatus bodyError(HttpServletRequest request) {
        try (var body = new PushbackInputStream(request.getInputStream())) {
            int first = body.read();
            if (first == -1) {
                return null;
            }
            if (request.getContentType() == null
                    || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(request.getContentType()))) {
                return HttpStatus.UNSUPPORTED_MEDIA_TYPE;
            }
            body.unread(first);
            byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                return HttpStatus.BAD_REQUEST;
            }
            try (JsonParser parser = json.createParser(bytes)) {
                if (parser.nextToken() == JsonToken.START_OBJECT && parser.nextToken() == JsonToken.END_OBJECT
                        && parser.nextToken() == null) {
                    return null;
                }
                return HttpStatus.BAD_REQUEST;
            }
        } catch (InvalidMediaTypeException failure) {
            return HttpStatus.UNSUPPORTED_MEDIA_TYPE;
        } catch (IOException failure) {
            return HttpStatus.BAD_REQUEST;
        }
    }

}
