package io.github.ltacode.aichatbot.conversation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {
    List<Conversation> findByCustomerSessionIdOrderByCreatedAtAscIdAsc(UUID customerSessionId);

    Optional<Conversation> findByIdAndCustomerSessionId(UUID id, UUID customerSessionId);

    boolean existsByIdAndCustomerSessionId(UUID id, UUID customerSessionId);

    @Query(value = "SELECT status FROM public.conversations WHERE id = :id AND customer_session_id = :sessionId", nativeQuery = true)
    Optional<String> findOwnedStatus(@Param("id") UUID id, @Param("sessionId") UUID sessionId);

    boolean existsByIdAndAssignedStaffIdAndStatus(UUID id, UUID assignedStaffId, ConversationStatus status);

    @Query(value = """
            SELECT status, last_message_seq AS "lastMessageSeq"
            FROM public.conversations
            WHERE id = :id AND customer_session_id = :sessionId
            FOR NO KEY UPDATE
            """, nativeQuery = true)
    Optional<SendState> lockOwnedForSend(@Param("id") UUID id, @Param("sessionId") UUID sessionId);

    @Query(value = """
            SELECT status, last_message_seq AS "lastMessageSeq", customer_session_id AS "sessionId"
            FROM public.conversations
            WHERE id = :id
            FOR NO KEY UPDATE
            """, nativeQuery = true)
    Optional<BotSendState> lockForBotReply(@Param("id") UUID id);

    @Query(value = """
            SELECT status, assigned_staff_id AS "assignedStaffId", last_message_seq AS "lastMessageSeq",
                   created_at AS "createdAt"
            FROM public.conversations
            WHERE id = :id
            FOR NO KEY UPDATE
            """, nativeQuery = true)
    Optional<ClaimState> lockForStaffClaim(@Param("id") UUID id);

    @Query(value = """
            SELECT status, assigned_staff_id AS "assignedStaffId", last_message_seq AS "lastMessageSeq"
            FROM public.conversations
            WHERE id = :id
            FOR NO KEY UPDATE
            """, nativeQuery = true)
    Optional<StaffSendState> lockForStaffSend(@Param("id") UUID id);

    @Modifying
    @Query(value = """
            UPDATE public.conversations
            SET status = 'WAITING_AGENT', updated_at = GREATEST(updated_at, statement_timestamp())
            WHERE id = :id AND status = 'BOT_ACTIVE'
            """, nativeQuery = true)
    int moveBotActiveToWaiting(@Param("id") UUID id);

    @Modifying
    @Query(value = """
            UPDATE public.conversations SET last_message_seq = :sequence
            WHERE id = :id AND customer_session_id = :sessionId
            """, nativeQuery = true)
    int updateOwnedMessageSequence(@Param("id") UUID id, @Param("sessionId") UUID sessionId,
                                   @Param("sequence") long sequence);

    @Modifying
    @Query(value = """
            UPDATE public.conversations SET last_message_seq = :sequence
            WHERE id = :id AND assigned_staff_id = :staffId AND status = 'AGENT_ACTIVE'
            """, nativeQuery = true)
    int updateStaffMessageSequence(@Param("id") UUID id, @Param("staffId") UUID staffId,
                                   @Param("sequence") long sequence);

    interface SendState {
        String getStatus();
        long getLastMessageSeq();
    }

    interface BotSendState extends SendState {
        UUID getSessionId();
    }

    interface StaffSendState extends SendState {
        UUID getAssignedStaffId();
    }

    interface ClaimState extends StaffSendState {
        Instant getCreatedAt();
    }
}
