package io.github.ltacode.aichatbot.session;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
@Profile("(local | test) & !migration")
public class GuestTokenService {
    private static final int TOKEN_BYTES = 32;
    private static final int ENCODED_LENGTH = 43;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final CustomerSessionRepository sessions;
    private final Clock clock;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public GuestTokenService(CustomerSessionRepository sessions, @Value("${chatbot.guest.ttl:#{null}}") String configuredTtl) {
        this(sessions, Clock.systemUTC(), configuredTtl);
    }

    GuestTokenService(CustomerSessionRepository sessions, Clock clock, String configuredTtl) {
        this.sessions = sessions;
        this.clock = clock;
        this.ttl = parseTtl(configuredTtl);
    }

    /** Prepares credentials for the caller's issuance transaction. The service performs no persistence here. */
    public IssuedToken issue() {
        if (ttl == null) {
            throw new IllegalStateException("Set chatbot.guest.ttl before issuing guest tokens");
        }
        Instant createdAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant expiresAt;
        try {
            expiresAt = createdAt.plus(ttl);
        } catch (DateTimeException | ArithmeticException failure) {
            throw new IllegalStateException("chatbot.guest.ttl produces an invalid expiration");
        }

        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String rawToken = ENCODER.encodeToString(bytes);
        return new IssuedToken(rawToken, hashToken(rawToken), createdAt, expiresAt);
    }

    /** Resolves a raw credential to a session ID while the stored session remains unexpired. */
    public Optional<UUID> validate(String rawToken) {
        return validateWithStatus(rawToken).sessionId();
    }

    /** Uses the same lookup as validate while preserving the contract's expired-session outcome. */
    public Validation validateWithStatus(String rawToken) {
        if (!isCanonicalToken(rawToken)) {
            return Validation.INVALID;
        }
        try {
            return sessions.findByPublicTokenHash(hashToken(rawToken))
                    .map(this::checkExpiry)
                    .orElse(Validation.INVALID);
        } catch (DataAccessException failure) {
            throw new IllegalStateException("Guest token validation unavailable");
        }
    }

    private Validation checkExpiry(CustomerSession session) {
        Instant expiresAt = session.getExpiresAt();
        if (expiresAt == null) {
            return Validation.INVALID;
        }
        if (!clock.instant().isBefore(expiresAt)) {
            return Validation.EXPIRED;
        }
        if (session.getCustomerId()!=null && (session.getAccountSessionId()==null
                || !sessions.accountSessionActive(session.getAccountSessionId(),session.getCustomerId()))) {
            return Validation.EXPIRED;
        }
        return new Validation(Optional.ofNullable(session.getId()), false);
    }

    static String hashToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    private static boolean isCanonicalToken(String rawToken) {
        if (rawToken == null || rawToken.length() != ENCODED_LENGTH) {
            return false;
        }
        try {
            return ENCODER.encodeToString(DECODER.decode(rawToken)).equals(rawToken);
        } catch (IllegalArgumentException failure) {
            return false;
        }
    }

    private static Duration parseTtl(String configuredTtl) {
        if (configuredTtl == null) {
            return null;
        }
        Duration duration;
        try {
            duration = Duration.parse(configuredTtl);
        } catch (DateTimeParseException | ArithmeticException failure) {
            throw new IllegalArgumentException("chatbot.guest.ttl must be an ISO-8601 duration");
        }
        if (duration.isZero() || duration.isNegative() || duration.getNano() % 1_000 != 0) {
            throw new IllegalArgumentException("chatbot.guest.ttl must be positive with whole-microsecond precision");
        }
        return duration;
    }

    public record Validation(Optional<UUID> sessionId, boolean expired) {
        private static final Validation INVALID = new Validation(Optional.empty(), false);
        private static final Validation EXPIRED = new Validation(Optional.empty(), true);
    }

    public record IssuedToken(@JsonIgnore String rawToken, @JsonIgnore String tokenHash,
                              Instant createdAt, Instant expiresAt) {
        @Override
        public String toString() {
            return "IssuedToken[redacted]";
        }
    }
}
