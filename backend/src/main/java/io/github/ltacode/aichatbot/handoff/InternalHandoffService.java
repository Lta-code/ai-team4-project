package io.github.ltacode.aichatbot.handoff;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.message.SenderType;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
public class InternalHandoffService {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,99}");
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final HandoffEventRepository audit;

    public InternalHandoffService(ConversationRepository conversations, MessageRepository messages,
                                  HandoffEventRepository audit) {
        this.conversations = conversations;
        this.messages = messages;
        this.audit = audit;
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public Outcome request(UUID conversationId, UUID customerMessageId, String reasonCode) {
        if (conversationId == null || customerMessageId == null || reasonCode == null || !CODE.matcher(reasonCode).matches()) {
            return Outcome.INVALID_SOURCE;
        }
        var locked = conversations.lockForBotReply(conversationId).orElse(null);
        if (locked == null || !messages.existsByIdAndConversationIdAndSenderType(
                customerMessageId, conversationId, SenderType.CUSTOMER)) {
            return Outcome.INVALID_SOURCE;
        }
        var state = ConversationStatus.valueOf(locked.getStatus());
        if (state == ConversationStatus.WAITING_AGENT) {
            return Outcome.ALREADY_WAITING;
        }
        if (state != ConversationStatus.BOT_ACTIVE) {
            return Outcome.STATE_SUPPRESSED;
        }
        if (conversations.moveBotActiveToWaiting(conversationId) != 1) {
            throw new IllegalStateException("Locked handoff transition did not update conversation");
        }
        HandoffEvent requested = new HandoffEvent();
        requested.setConversationId(conversationId);
        requested.setEventType(HandoffEventType.REQUESTED);
        requested.setReason(reasonCode);
        audit.saveAndFlush(requested);
        return Outcome.COMMITTED;
    }

    public enum Outcome { COMMITTED, ALREADY_WAITING, STATE_SUPPRESSED, INVALID_SOURCE }
}
