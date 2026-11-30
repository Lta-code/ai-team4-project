package io.github.ltacode.aichatbot.staff;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.transaction.TransactionException;

public final class StaffAuthentication {
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9.!#$%&'*+/=?^_\u0060{|}~-]{1,64}@[a-z0-9-]+(?:\\.[a-z0-9-]+)+");
    private static final Pattern HASH = Pattern.compile("\\$argon2id\\$v=19\\$m=19456,t=2,p=1\\$[A-Za-z0-9+/]{22}\\$[A-Za-z0-9+/]{43}");
    private final JdbcClient db;
    private final StaffSessions sessions;
    private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
    private final String dummy = encoder.encode(UUID.randomUUID().toString());

    StaffAuthentication(JdbcClient db, StaffSessions sessions) {
        this.db = db;
        this.sessions = sessions;
    }

    StaffPrincipal verify(String normalizedEmail, String password) {
        try {
            var matches = db.sql("""
                    SELECT id,email,role,is_active,password_hash FROM public.staff_users
                    WHERE lower(email) = :email LIMIT 2
                    """).param("email", normalizedEmail)
                    .query((row, index) -> new LoginRow(principal(row.getObject("id", UUID.class), row.getString("email"),
                            row.getString("role"), row.getBoolean("is_active")), row.getString("password_hash"))).list();
            var account = matches.size() == 1 ? matches.getFirst() : null;
            boolean supported = account != null && account.principal() != null && account.hash() != null
                    && HASH.matcher(account.hash()).matches();
            boolean matched = encoder.matches(password, supported ? account.hash() : dummy);
            return supported && matched ? account.principal() : null;
        } catch (DataAccessException | TransactionException failure) {
            throw new StaffUnavailable();
        }
    }

    public StaffPrincipal resolve(String token) {
        UUID staffId = sessions.resolve(token);
        if (staffId == null) {
            return null;
        }
        try {
            // The role and active flag are read for every authenticated request.
            var current = db.sql("SELECT id,email,role,is_active FROM public.staff_users WHERE id = :id")
                    .param("id", staffId)
                    .query((row, index) -> new AccountRow(row.getString("email"), row.getString("role"), row.getBoolean("is_active")))
                    .optional().orElse(null);
            StaffPrincipal principal = current == null ? null
                    : principal(staffId, current.email(), current.role(), current.active());
            if (principal == null) {
                sessions.revokeStaff(staffId);
            }
            return principal;
        } catch (DataAccessException | TransactionException failure) {
            throw new StaffUnavailable();
        }
    }

    static String normalizedEmail(String email) {
        if (email == null || email.length() > 255 || email.chars().anyMatch(cp -> cp > 127)) {
            return null;
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        return EMAIL.matcher(normalized).matches() ? normalized : null;
    }

    static boolean validPassword(String password) {
        return password != null && !password.isEmpty() && password.length() <= 1024
                && password.codePoints().noneMatch(cp -> cp == 0 || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE)
                && password.getBytes(StandardCharsets.UTF_8).length <= 1024;
    }

    private static StaffPrincipal principal(UUID id, String email, String role, boolean active) {
        if (!active || email == null) {
            return null;
        }
        return switch (role == null ? "" : role) {
            case "STAFF" -> new StaffPrincipal(id, email, StaffRole.STAFF);
            case "ADMIN" -> new StaffPrincipal(id, email, StaffRole.ADMIN);
            default -> null;
        };
    }

    private record LoginRow(StaffPrincipal principal, String hash) {
        @Override
        public String toString() {
            return "LoginRow[redacted]";
        }
    }

    private record AccountRow(String email, String role, boolean active) { }

    static final class StaffUnavailable extends RuntimeException { }
}
