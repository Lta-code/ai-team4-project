package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("(local | test) & !migration")
public class StaffConversationAccess {
    private final ConversationRepository conversations;

    public StaffConversationAccess(ConversationRepository conversations) {
        this.conversations = conversations;
    }

    public boolean canAccessAssignedActive(UUID conversationId, StaffPrincipal principal) {
        return conversationId != null && principal != null
                && conversations.existsByIdAndAssignedStaffIdAndStatus(
                        conversationId, principal.staffId(), ConversationStatus.AGENT_ACTIVE);
    }
}
