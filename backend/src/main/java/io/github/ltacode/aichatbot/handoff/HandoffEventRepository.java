package io.github.ltacode.aichatbot.handoff;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandoffEventRepository extends JpaRepository<HandoffEvent, UUID> {
    List<HandoffEvent> findByConversationIdOrderByCreatedAtAscIdAsc(UUID conversationId);
}
