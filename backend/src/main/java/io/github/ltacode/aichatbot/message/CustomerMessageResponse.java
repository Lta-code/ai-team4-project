package io.github.ltacode.aichatbot.message;

import java.time.Instant;
import java.util.UUID;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;

public record CustomerMessageResponse(UUID messageId, UUID conversationId, UUID clientMessageId, String sequenceNo,
                                      SenderType senderType, String content, UUID repliedToMessageId, Instant createdAt,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) Integer metadataVersion,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) String replyKind,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) List<BotResponseMetadata.ProductSnapshot> suggestedProducts,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) List<String> quickReplies,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) List<BotResponseMetadata.QuickReply> quickReplyActions,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) BotResponseMetadata.ResultInfo resultInfo) {
    public CustomerMessageResponse(UUID messageId, UUID conversationId, UUID clientMessageId, String sequenceNo,
                                   SenderType senderType, String content, UUID repliedToMessageId, Instant createdAt) {
        this(messageId,conversationId,clientMessageId,sequenceNo,senderType,content,repliedToMessageId,createdAt,null,null,null,null,null,null);
    }
    static CustomerMessageResponse from(Message message) {
        var metadata = message.getSenderType() == SenderType.BOT ? BotResponseMetadata.read(message.getResponseMetadata()) : null;
        return new CustomerMessageResponse(message.getId(), message.getConversationId(), message.getClientMessageId(),
                message.getSequenceNo().toString(), message.getSenderType(), message.getContent(),
                message.getRepliedToMessageId(), message.getCreatedAt(), metadata == null ? null : metadata.version(),
                metadata == null ? null : metadata.replyKind(), metadata == null ? null : metadata.suggestedProducts(),
                metadata == null ? null : metadata.quickReplies().stream().map(BotResponseMetadata.QuickReply::message).toList(),
                metadata == null ? null : metadata.quickReplies(), metadata == null ? null : metadata.resultInfo());
    }

    @Override
    public String toString() {
        return "CustomerMessageResponse[messageId=" + messageId + ", sequenceNo=" + sequenceNo + "]";
    }
}
