package io.github.ltacode.aichatbot.message;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    Optional<Message> findByConversationIdAndClientMessageId(UUID conversationId, UUID clientMessageId);
    List<Message> findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(UUID conversationId, Long afterSequence);
}
