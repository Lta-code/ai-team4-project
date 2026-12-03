package io.github.ltacode.aichatbot.staff;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** Reuses the same verifier, throttle and session store as the legacy Staff login. */
@Service
@Profile("(local | test) & !migration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class UnifiedStaffLogin {
    private final StaffAuthentication authentication;
    private final StaffSessions sessions;
    private final StaffLoginThrottle throttle;

    UnifiedStaffLogin(StaffAuthentication authentication, StaffSessions sessions, StaffLoginThrottle throttle) {
        this.authentication = authentication;
        this.sessions = sessions;
        this.throttle = throttle;
    }

    public LoginResponse login(String peer, String identifier, String password,
                                                    String previousToken, Runnable revokeCustomer) {
        String email = StaffAuthentication.normalizedEmail(identifier);
        if (email == null || !StaffAuthentication.validPassword(password)) throw new Rejected();
        var admission = throttle.admit(peer, email);
        if (admission.attempt() == null) throw new Limited(admission.retryAfterSeconds());
        try (var attempt = admission.attempt()) {
            var staff = authentication.verify(email, password);
            if (staff == null) {
                attempt.rejectCredentials();
                throw new Rejected();
            }
            var issued = sessions.issue(staff.staffId());
            if (issued == null) throw new Unavailable();
            try {
                revokeCustomer.run();
            } catch (RuntimeException failure) {
                sessions.revoke(issued.token());
                throw failure;
            }
            sessions.revoke(previousToken);
            return new LoginResponse(staff.staffId(), staff.email(), staff.role(),
                    issued.token(), "Bearer", issued.expiresAt());
        } catch (StaffAuthentication.StaffUnavailable failure) {
            throw new Unavailable();
        }
    }

    public static String previousToken(HttpServletRequest request) { return StaffSessions.bearer(request); }
    public void revoke(String token) { sessions.revoke(token); }

    public record LoginResponse(UUID staffId, String email, StaffRole role, String accessToken, String tokenType, Instant expiresAt) {
        @Override public String toString() { return "InternalLoginResponse[redacted]"; }
    }

    public static final class Rejected extends RuntimeException { }
    public static final class Unavailable extends RuntimeException { }
    public static final class Limited extends RuntimeException {
        public final long retryAfterSeconds;
        Limited(long retryAfterSeconds) { this.retryAfterSeconds = retryAfterSeconds; }
    }
}
