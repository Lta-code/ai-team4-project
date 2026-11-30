package io.github.ltacode.aichatbot.staff;

import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@Profile("(local | test) & !migration")
public class StaffAccountLock {
    private final JdbcClient db;

    StaffAccountLock(JdbcClient db) {
        this.db = db;
    }

    /** Recheck authorization and hold the account lock in the caller's write transaction. */
    public Access lock(UUID staffId) {
        return lock(staffId, StaffRole.STAFF, Access.STAFF);
    }

    public Access lockAdmin(UUID staffId) {
        return lock(staffId, StaffRole.ADMIN, Access.ADMIN);
    }

    private Access lock(UUID staffId, StaffRole required, Access granted) {
        db.sql("SET LOCAL lock_timeout = '4s'").update();
        var account = db.sql("""
                SELECT role, is_active FROM public.staff_users WHERE id = :id FOR SHARE
                """).param("id", staffId)
                .query((row, index) -> new Account(row.getString("role"), row.getBoolean("is_active")))
                .optional().orElse(null);
        if (account == null || !account.active()) {
            return Access.UNAUTHENTICATED;
        }
        return required.name().equals(account.role()) ? granted : Access.FORBIDDEN;
    }

    public enum Access { STAFF, ADMIN, UNAUTHENTICATED, FORBIDDEN }

    private record Account(String role, boolean active) { }
}
