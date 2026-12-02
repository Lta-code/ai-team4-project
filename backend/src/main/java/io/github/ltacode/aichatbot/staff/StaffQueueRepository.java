package io.github.ltacode.aichatbot.staff;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@Profile("(local | test) & !migration")
class StaffQueueRepository {
    static final String QUERY = """
            SELECT c.id, c.status, c.created_at, a.id AS account_id, a.full_name, a.username
            FROM public.conversations c
            JOIN public.customer_sessions s ON s.id=c.customer_session_id
            LEFT JOIN public.customers a ON a.id=s.customer_id
            WHERE c.status = 'WAITING_AGENT' AND c.assigned_staff_id IS NULL
            ORDER BY c.created_at, c.id
            LIMIT :limit OFFSET :offset
            """;

    private final JdbcClient db;

    StaffQueueRepository(JdbcClient db) {
        this.db = db;
    }

    List<StaffQueueService.QueueItem> list(int limit, long offset) {
        return db.sql(QUERY).param("limit", limit).param("offset", offset)
                .query((row, index) -> new StaffQueueService.QueueItem(row.getObject("id", UUID.class),
                        row.getString("status"), row.getObject("created_at", OffsetDateTime.class).toInstant(),
                        row.getObject("account_id",UUID.class)==null ? null : new io.github.ltacode.aichatbot.customer.CustomerIdentity(
                                row.getObject("account_id",UUID.class),row.getString("full_name"),row.getString("username"))))
                .list();
    }
}
