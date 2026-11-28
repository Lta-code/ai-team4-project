package io.github.ltacode.aichatbot.conversation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {
    List<Conversation> findByCustomerSessionIdOrderByCreatedAtAscIdAsc(UUID customerSessionId);

    Optional<Conversation> findByIdAndCustomerSessionId(UUID id, UUID customerSessionId);
}
