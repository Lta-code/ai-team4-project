package io.github.ltacode.aichatbot.staff;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
class StaffQueueService {
    static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE = 999;
    private static final int MAX_PAGE_SIZE = 100;

    private final StaffQueueRepository conversations;

    StaffQueueService(StaffQueueRepository conversations) {
        this.conversations = conversations;
    }

    @Transactional(readOnly = true, timeout = 5)
    public QueuePage list(int page, int pageSize) {
        if (page < 0 || page > MAX_PAGE || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Invalid queue pagination");
        }
        var rows = conversations.list(pageSize + 1, (long) page * pageSize);
        boolean hasMore = page < MAX_PAGE && rows.size() > pageSize;
        return new QueuePage(rows.stream().limit(pageSize).toList(), page, pageSize, hasMore);
    }

    record QueuePage(List<QueueItem> conversations, int page, int pageSize, boolean hasMore) { }

    record QueueItem(UUID conversationId, String status, Instant createdAt, io.github.ltacode.aichatbot.customer.CustomerIdentity customer) {
        QueueItem(UUID id,String status,Instant created) { this(id,status,created,null); }
    }
}
