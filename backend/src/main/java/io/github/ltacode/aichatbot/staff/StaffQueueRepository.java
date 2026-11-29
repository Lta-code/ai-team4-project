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
            SELECT id, status, created_at
            FROM public.conversations
            WHERE status = 'WAITING_AGENT' AND assigned_staff_id IS NULL
            ORDER BY created_at, id
            LIMIT :limit OFFSET :offset
            """;

    private final JdbcClient db;

    StaffQueueRepository(JdbcClient db) {
        this.db = db;
    }

    List<StaffQueueService.QueueItem> list(int limit, long offset) {
        return db.sql(QUERY).param("limit", limit).param("offset", offset)
                .query((row, index) -> new StaffQueueService.QueueItem(row.getObject("id", UUID.class),
                        row.getString("status"), row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
