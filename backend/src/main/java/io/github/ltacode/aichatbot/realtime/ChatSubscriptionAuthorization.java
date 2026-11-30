package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.staff.StaffRole;
import java.util.UUID;
import java.util.regex.Pattern;

final class ChatSubscriptionAuthorization {
    private static final String STAFF_EVENTS = "/user/queue/staff-events";
    private static final Pattern CONVERSATION = Pattern.compile(
            "/user/queue/conversations/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})/(messages|state)");

    private final ConversationRepository conversations;

    ChatSubscriptionAuthorization(ConversationRepository conversations) {
        this.conversations = conversations;
    }

    boolean permits(String destination, UUID identity, StaffRole staffRole) {
        if (STAFF_EVENTS.equals(destination)) {
            return staffRole == StaffRole.STAFF || staffRole == StaffRole.ADMIN;
        }
        if (destination == null || staffRole == StaffRole.ADMIN) {
            return false;
        }
        var match = CONVERSATION.matcher(destination);
        if (!match.matches()) {
            return false;
        }
        UUID conversationId = UUID.fromString(match.group(1));
        return staffRole == StaffRole.STAFF
                ? conversations.existsByIdAndAssignedStaffIdAndStatus(conversationId, identity, ConversationStatus.AGENT_ACTIVE)
                : conversations.existsByIdAndCustomerSessionId(conversationId, identity);
    }
}
