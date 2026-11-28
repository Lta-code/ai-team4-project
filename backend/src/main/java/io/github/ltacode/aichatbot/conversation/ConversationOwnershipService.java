package io.github.ltacode.aichatbot.conversation;

import io.github.ltacode.aichatbot.session.GuestPrincipal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("(local | test) & !migration")
public class ConversationOwnershipService {
    private final ConversationRepository conversations;

    public ConversationOwnershipService(ConversationRepository conversations) {
        this.conversations = conversations;
    }

    /** Future mutation callers must perform this scoped lookup inside their write transaction. */
    public Optional<Conversation> findOwned(UUID conversationId, GuestPrincipal principal) {
        if (conversationId == null || principal == null) {
            return Optional.empty();
        }
        return conversations.findByIdAndCustomerSessionId(conversationId, principal.sessionId());
    }
}
