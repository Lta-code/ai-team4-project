package io.github.ltacode.aichatbot.message;

import java.time.Instant;
import java.util.UUID;

public record CustomerMessageResponse(UUID messageId, UUID conversationId, UUID clientMessageId, String sequenceNo,
                                      SenderType senderType, String content, UUID repliedToMessageId, Instant createdAt) {
    static CustomerMessageResponse from(Message message) {
        return new CustomerMessageResponse(message.getId(), message.getConversationId(), message.getClientMessageId(),
                message.getSequenceNo().toString(), message.getSenderType(), message.getContent(),
                message.getRepliedToMessageId(), message.getCreatedAt());
    }

    @Override
    public String toString() {
        return "CustomerMessageResponse[messageId=" + messageId + ", sequenceNo=" + sequenceNo + "]";
    }
}
