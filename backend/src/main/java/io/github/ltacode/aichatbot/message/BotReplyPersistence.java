package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Profile("(local | test) & !migration")
public class BotReplyPersistence {
    private static final Logger LOG = LoggerFactory.getLogger(BotReplyPersistence.class);
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ApplicationEventPublisher events;

    public BotReplyPersistence(ConversationRepository conversations, MessageRepository messages,
                               ApplicationEventPublisher events) {
        this.conversations = conversations;
        this.messages = messages;
        this.events = events;
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public Outcome persist(UUID conversationId, UUID targetId, String content) {
        return persist(conversationId,targetId,content,null);
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public Outcome persist(UUID conversationId, UUID targetId, String content, BotResponseMetadata metadata) {
        var snapshot = metadata == null ? null : metadata.toJson();
        if (!CustomerText.usableLiteral(content)) {
            return Outcome.INVALID_CONTENT;
        }
        if (conversationId == null || targetId == null) {
            return Outcome.INVALID_TARGET;
        }
        var state = conversations.lockForBotReply(conversationId).orElse(null);
        if (state == null) {
            return Outcome.INVALID_TARGET;
        }
        if (!ConversationStatus.BOT_ACTIVE.name().equals(state.getStatus())) {
            return Outcome.STATE_SUPPRESSED;
        }
        if (!messages.existsByIdAndConversationIdAndSenderType(targetId, conversationId, SenderType.CUSTOMER)) {
            return Outcome.INVALID_TARGET;
        }

        UUID clientKey = clientKey(targetId);
        var replies = messages.findFirst2ByConversationIdAndRepliedToMessageIdAndSenderType(
                conversationId, targetId, SenderType.BOT);
        var keyOwner = messages.findByConversationIdAndClientMessageId(conversationId, clientKey).orElse(null);
        if (!replies.isEmpty()) {
            Message prior = replies.getFirst();
            return replies.size() == 1 && (keyOwner == null || prior.getId().equals(keyOwner.getId()))
                    && prior.getSenderType() == SenderType.BOT && conversationId.equals(prior.getConversationId())
                    && targetId.equals(prior.getRepliedToMessageId()) && prior.getSenderStaffUserId() == null
                    && content.equals(prior.getContent())
                    && (metadata == null ? prior.getResponseMetadata() == null
                        : metadata.equals(BotResponseMetadata.read(prior.getResponseMetadata()))) ? Outcome.ALREADY_EXISTS : Outcome.CONFLICT;
        }
        if (keyOwner != null) {
            return Outcome.CONFLICT;
        }

        long sequence = Math.incrementExact(state.getLastMessageSeq());
        if (conversations.updateOwnedMessageSequence(conversationId, state.getSessionId(), sequence) != 1) {
            throw new IllegalStateException("BOT message counter update failed");
        }
        Message reply = new Message();
        reply.setConversationId(conversationId);
        reply.setRepliedToMessageId(targetId);
        reply.setClientMessageId(clientKey);
        reply.setSequenceNo(sequence);
        reply.setSenderType(SenderType.BOT);
        reply.setContent(content);
        reply.setResponseMetadata(snapshot);
        var inserted = messages.saveAndFlush(reply);
        registerNotification(new BotMessageCommitted(inserted.getId(), conversationId, sequence));
        return Outcome.CREATED;
    }

    static UUID clientKey(UUID targetId) {
        return UUID.nameUUIDFromBytes(("ai-chatbot:be25:bot-reply:" + targetId).getBytes(StandardCharsets.UTF_8));
    }

    private void registerNotification(BotMessageCommitted event) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    events.publishEvent(event);
                } catch (RuntimeException failure) {
                    LOG.warn("BOT notification failed messageId={}", event.messageId());
                }
            }
        });
    }

    public enum Outcome { CREATED, ALREADY_EXISTS, CONFLICT, STATE_SUPPRESSED, INVALID_TARGET, INVALID_CONTENT }
}
