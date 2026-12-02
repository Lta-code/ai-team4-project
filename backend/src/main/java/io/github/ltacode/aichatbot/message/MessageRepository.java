package io.github.ltacode.aichatbot.message;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    @Query("select m.senderType from Message m where m.id = :id")
    Optional<SenderType> findSenderTypeById(@Param("id") UUID id);

    @Query("select m.conversationId from Message m where m.id = :id and m.senderType = io.github.ltacode.aichatbot.message.SenderType.CUSTOMER")
    Optional<UUID> findCustomerConversationId(@Param("id") UUID id);

    boolean existsByIdAndConversationIdAndSenderType(UUID id, UUID conversationId, SenderType senderType);

    List<Message> findFirst2ByConversationIdAndRepliedToMessageIdAndSenderType(UUID conversationId, UUID targetId,
                                                                              SenderType senderType);

    @Query(value = """
            SELECT m.content
            FROM public.messages m
            JOIN public.conversations c ON c.id = m.conversation_id
            WHERE m.id = :id AND m.sender_type = 'CUSTOMER' AND c.status = 'BOT_ACTIVE'
            """, nativeQuery = true)
    Optional<String> findBotActiveCustomerContent(@Param("id") UUID id);

    Optional<Message> findByConversationIdAndClientMessageId(UUID conversationId, UUID clientMessageId);
    List<Message> findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(UUID conversationId, Long afterSequence);

    @Query(value = """
            SELECT m.*
            FROM public.messages m
            JOIN public.conversations c ON c.id = m.conversation_id
            WHERE m.conversation_id = :conversationId AND c.customer_session_id = :sessionId
                AND m.sequence_no > :afterSeq
            ORDER BY m.sequence_no ASC
            LIMIT :rowLimit
            """, nativeQuery = true)
    List<Message> findOwnedHistoryPage(@Param("conversationId") UUID conversationId, @Param("sessionId") UUID sessionId,
                                       @Param("afterSeq") long afterSeq, @Param("rowLimit") int rowLimit);

    @Query(value = """
            SELECT m.* FROM public.messages m
            JOIN public.conversations c ON c.id = m.conversation_id
            WHERE m.conversation_id = :conversationId AND c.assigned_staff_id = :staffId
                AND c.status = 'AGENT_ACTIVE' AND m.sequence_no > :afterSeq
            ORDER BY m.sequence_no ASC LIMIT :rowLimit
            """, nativeQuery = true)
    List<Message> findAssignedHistoryPage(@Param("conversationId") UUID conversationId, @Param("staffId") UUID staffId,
                                         @Param("afterSeq") long afterSeq, @Param("rowLimit") int rowLimit);
}
