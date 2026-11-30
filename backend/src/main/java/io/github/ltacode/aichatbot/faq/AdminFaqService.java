package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.faq.AdminFaqRepository.Fields;
import io.github.ltacode.aichatbot.faq.AdminFaqRepository.Row;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.staff.StaffAccountLock;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
class AdminFaqService {
    static final int MAX_PAGE = 999;
    static final int MAX_PAGE_SIZE = 100;
    static final int DEFAULT_PAGE_SIZE = 50;

    private final AdminFaqRepository faqs;
    private final StaffAccountLock accounts;

    AdminFaqService(AdminFaqRepository faqs, StaffAccountLock accounts) {
        this.faqs = faqs;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true, timeout = 5)
    public FaqPage list(String q, IntentCode intent, String subtopic, Boolean active, int page, int size) {
        var rows = faqs.list(q, intent, subtopic, active, size + 1, (long) page * size);
        return new FaqPage(rows.stream().limit(size).map(AdminFaq::from).toList(), page, size,
                page < MAX_PAGE && rows.size() > size);
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public AdminFaq create(StaffPrincipal principal, Fields fields) {
        requireAdmin(principal);
        return AdminFaq.from(faqs.insert(fields));
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public AdminFaq patch(StaffPrincipal principal, UUID id, Fields changes) {
        requireAdmin(principal);
        var row = faqs.lock(id).orElseThrow(() -> new Rejected(Reason.NOT_FOUND));
        var old = row.fields();
        var merged = new Fields(Objects.requireNonNullElse(changes.intentCode(), old.intentCode()),
                Objects.requireNonNullElse(changes.subtopic(), old.subtopic()),
                Objects.requireNonNullElse(changes.question(), old.question()),
                Objects.requireNonNullElse(changes.answerTemplate(), old.answerTemplate()),
                Objects.requireNonNullElse(changes.active(), old.active()));
        return AdminFaq.from(old.equals(merged) ? row : faqs.update(id, merged));
    }

    private void requireAdmin(StaffPrincipal principal) {
        switch (accounts.lockAdmin(principal.staffId())) {
            case ADMIN -> { }
            case UNAUTHENTICATED -> throw new Rejected(Reason.UNAUTHENTICATED);
            default -> throw new Rejected(Reason.FORBIDDEN);
        }
    }

    record FaqPage(List<AdminFaq> faqs, int page, int pageSize, boolean hasMore) { }

    record AdminFaq(UUID id, IntentCode intentCode, String subtopic, String question, String answerTemplate,
                    boolean isActive, Instant updatedAt) {
        private static AdminFaq from(Row row) {
            var fields = row.fields();
            return new AdminFaq(row.id(), fields.intentCode(), fields.subtopic(), fields.question(),
                    fields.answerTemplate(), fields.active(), row.updatedAt());
        }
    }

    enum Reason { UNAUTHENTICATED, FORBIDDEN, NOT_FOUND }

    static final class Rejected extends RuntimeException {
        final Reason reason;

        private Rejected(Reason reason) {
            this.reason = reason;
        }
    }
}
