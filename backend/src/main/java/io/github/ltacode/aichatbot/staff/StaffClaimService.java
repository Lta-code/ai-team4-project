package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.handoff.HandoffEvent;
import io.github.ltacode.aichatbot.handoff.HandoffEventRepository;
import io.github.ltacode.aichatbot.handoff.HandoffEventType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
class StaffClaimService {
    private final JdbcClient db;
    private final ConversationRepository conversations;
    private final HandoffEventRepository audit;

    StaffClaimService(JdbcClient db, ConversationRepository conversations, HandoffEventRepository audit) {
        this.db = db;
        this.conversations = conversations;
        this.audit = audit;
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public Result claim(UUID conversationId, StaffPrincipal principal) {
        // Bound PostgreSQL lock waits below the transaction deadline. SET LOCAL ends with the transaction.
        db.sql("SET LOCAL lock_timeout = '4s'").update();
        UUID staffId = principal.staffId();
        var account = db.sql("""
                SELECT role, is_active FROM public.staff_users WHERE id = :id FOR SHARE
                """).param("id", staffId)
                .query((row, index) -> new Account(row.getString("role"), row.getBoolean("is_active")))
                .optional().orElse(null);
        if (account == null || !account.active()) {
            return new Result(Outcome.UNAUTHENTICATED, null);
        }
        if (!StaffRole.STAFF.name().equals(account.role())) {
            return new Result(Outcome.FORBIDDEN, null);
        }

        var state = conversations.lockForStaffClaim(conversationId).orElse(null);
        if (state == null) {
            return new Result(Outcome.NOT_FOUND, null);
        }
        if (!ConversationStatus.WAITING_AGENT.name().equals(state.getStatus()) || state.getAssignedStaffId() != null) {
            return new Result(Outcome.CONFLICT, null);
        }

        Instant updatedAt = db.sql("""
                UPDATE public.conversations
                SET status = 'AGENT_ACTIVE', assigned_staff_id = :staffId,
                    updated_at = GREATEST(updated_at, statement_timestamp())
                WHERE id = :id AND status = 'WAITING_AGENT' AND assigned_staff_id IS NULL
                RETURNING updated_at
                """).param("staffId", staffId).param("id", conversationId)
                .query((row, index) -> row.getObject("updated_at", OffsetDateTime.class).toInstant()).single();

        var event = new HandoffEvent();
        event.setConversationId(conversationId);
        event.setStaffUserId(staffId);
        event.setEventType(HandoffEventType.CLAIMED);
        event.setReason("STAFF_CLAIM");
        audit.saveAndFlush(event);

        return new Result(Outcome.CLAIMED, new Claim(conversationId, ConversationStatus.AGENT_ACTIVE,
                Long.toString(state.getLastMessageSeq()), true, state.getCreatedAt(), updatedAt, staffId));
    }

    enum Outcome { CLAIMED, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, CONFLICT }

    record Result(Outcome outcome, Claim claim) { }

    record Claim(UUID conversationId, ConversationStatus status, String lastMessageSeq, boolean assignedToMe,
                 Instant createdAt, Instant updatedAt, UUID assignedStaffId) { }

    private record Account(String role, boolean active) { }
}
