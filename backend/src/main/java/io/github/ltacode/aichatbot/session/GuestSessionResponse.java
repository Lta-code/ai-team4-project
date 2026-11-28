package io.github.ltacode.aichatbot.session;

import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.time.Instant;
import java.util.UUID;

public record GuestSessionResponse(String sessionToken, UUID conversationId, ConversationStatus status,
                                   Instant createdAt, Instant expiresAt) {
    @Override
    public String toString() {
        return "GuestSessionResponse[conversationId=" + conversationId + ", status=" + status + "]";
    }
}
