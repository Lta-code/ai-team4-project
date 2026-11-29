package io.github.ltacode.aichatbot.staff;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;

final class StaffSessions {
    private static final Duration TTL = Duration.ofHours(2);
    private static final String PREFIX = "st_";
    private static final Pattern TOKEN = Pattern.compile("st_[A-Za-z0-9_-]{43}");
    private static final Pattern HEADER = Pattern.compile("(?i:Bearer) +(st_[A-Za-z0-9_-]{43})");
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Session> active = new HashMap<>();
    private final Clock clock;
    private final int capacity;
    private final int perAccount;

    StaffSessions(Clock clock, int capacity, int perAccount) {
        this.clock = clock;
        this.capacity = capacity;
        this.perAccount = perAccount;
    }

    synchronized Issued issue(UUID staffId) {
        Instant now = clock.instant();
        active.values().removeIf(session -> !now.isBefore(session.expiresAt()));
        long current = active.values().stream().filter(session -> session.staffId().equals(staffId)).count();
        boolean rotateCurrent = perAccount == 1 && current == 1;
        if (!rotateCurrent && (active.size() >= capacity || current >= perAccount)) {
            return null;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = PREFIX + BASE64.encodeToString(bytes);
        String digest = digest(token);
        if (active.containsKey(digest)) {
            return null;
        }
        if (rotateCurrent) {
            revokeStaff(staffId);
        }
        Instant expiresAt = now.plus(TTL);
        active.put(digest, new Session(staffId, expiresAt));
        return new Issued(token, expiresAt);
    }

    synchronized UUID resolve(String token) {
        if (!valid(token)) {
            return null;
        }
        String key = digest(token);
        Session session = active.get(key);
        if (session == null) {
            return null;
        }
        if (!clock.instant().isBefore(session.expiresAt())) {
            active.remove(key);
            return null;
        }
        return session.staffId();
    }

    synchronized void revoke(String token) {
        if (valid(token)) {
            active.remove(digest(token));
        }
    }

    synchronized void revokeStaff(UUID staffId) {
        active.values().removeIf(session -> session.staffId().equals(staffId));
    }

    static String bearer(HttpServletRequest request) {
        var values = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!values.hasMoreElements()) {
            return null;
        }
        String header = values.nextElement();
        if (values.hasMoreElements() || header.length() > 80) {
            return null;
        }
        var match = HEADER.matcher(header);
        return match.matches() ? match.group(1) : null;
    }

    private static boolean valid(String token) {
        return token != null && token.length() == 46 && TOKEN.matcher(token).matches();
    }

    private static String digest(String token) {
        try {
            return BASE64.encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Staff token digest unavailable");
        }
    }

    record Issued(String token, Instant expiresAt) {
        @Override
        public String toString() {
            return "Issued[expiresAt=" + expiresAt + "]";
        }
    }

    private record Session(UUID staffId, Instant expiresAt) { }
}
