package io.github.ltacode.aichatbot.conversation;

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

    @Query(value = """
            SELECT status, last_message_seq AS "lastMessageSeq"
            FROM public.conversations
            WHERE id = :id AND customer_session_id = :sessionId
            FOR NO KEY UPDATE
            """, nativeQuery = true)
    Optional<SendState> lockOwnedForSend(@Param("id") UUID id, @Param("sessionId") UUID sessionId);

    @Modifying
    @Query(value = """
            UPDATE public.conversations SET last_message_seq = :sequence
            WHERE id = :id AND customer_session_id = :sessionId
            """, nativeQuery = true)
    int updateOwnedMessageSequence(@Param("id") UUID id, @Param("sessionId") UUID sessionId,
                                   @Param("sequence") long sequence);

    interface SendState {
        String getStatus();
        long getLastMessageSeq();
    }
}
