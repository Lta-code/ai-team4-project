package io.github.ltacode.aichatbot.handoff;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.message.Message;
import java.nio.charset.StandardCharsets;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
public class InternalHandoffService {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,99}");
    private static final String GUEST_REQUEST = "GUEST_REQUEST";
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final HandoffEventRepository audit;
    private final ApplicationEventPublisher events;

    public InternalHandoffService(ConversationRepository conversations, MessageRepository messages,
                                  HandoffEventRepository audit, ApplicationEventPublisher events) {
        this.conversations = conversations;
        this.messages = messages;
        this.audit = audit;
        this.events = events;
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
        var result = transition(conversationId, ConversationStatus.valueOf(locked.getStatus()), reasonCode);
        if (result == Transition.COMMITTED) {
            appendNotice(conversationId, locked.getSessionId(), locked.getLastMessageSeq(), reasonCode);
        }
        return switch (result) {
            case COMMITTED -> Outcome.COMMITTED;
            case ALREADY_WAITING -> Outcome.ALREADY_WAITING;
            case AGENT_ACTIVE, CLOSED -> Outcome.STATE_SUPPRESSED;
        };
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public GuestOutcome requestGuest(UUID conversationId, GuestPrincipal principal) {
        if (conversationId == null || principal == null) {
            return GuestOutcome.NOT_FOUND;
        }
        var locked = conversations.lockOwnedForSend(conversationId, principal.sessionId()).orElse(null);
        if (locked == null) {
            return GuestOutcome.NOT_FOUND;
        }
        var result = transition(conversationId, ConversationStatus.valueOf(locked.getStatus()), GUEST_REQUEST);
        if (result == Transition.COMMITTED) {
            appendNotice(conversationId, principal.sessionId(), locked.getLastMessageSeq(), GUEST_REQUEST);
        }
        return switch (result) {
            case COMMITTED, ALREADY_WAITING -> GuestOutcome.ACCEPTED;
            case AGENT_ACTIVE -> GuestOutcome.INVALID_TRANSITION;
            case CLOSED -> GuestOutcome.CLOSED;
        };
    }

    private Transition transition(UUID conversationId, ConversationStatus state, String reasonCode) {
        return switch (state) {
            case BOT_ACTIVE -> moveToWaiting(conversationId, reasonCode);
            case WAITING_AGENT -> Transition.ALREADY_WAITING;
            case AGENT_ACTIVE -> Transition.AGENT_ACTIVE;
            case CLOSED -> Transition.CLOSED;
        };
    }

    private Transition moveToWaiting(UUID conversationId, String reasonCode) {
        if (conversations.moveBotActiveToWaiting(conversationId) != 1) {
            throw new IllegalStateException("Locked handoff transition did not update conversation");
        }
        HandoffEvent requested = new HandoffEvent();
        requested.setConversationId(conversationId);
        requested.setEventType(HandoffEventType.REQUESTED);
        requested.setReason(reasonCode);
        audit.saveAndFlush(requested);
        return Transition.COMMITTED;
    }

    private void appendNotice(UUID conversationId, UUID sessionId, long lastSeq, String reason) {
        long sequence = Math.incrementExact(lastSeq);
        if (conversations.updateOwnedMessageSequence(conversationId, sessionId, sequence) != 1) {
            throw new IllegalStateException("Handoff notice counter update failed");
        }
        Message notice = new Message();
        notice.setConversationId(conversationId);
        notice.setClientMessageId(UUID.nameUUIDFromBytes(("handoff:" + conversationId + ":" + sequence).getBytes(StandardCharsets.UTF_8)));
        notice.setSequenceNo(sequence);
        notice.setSenderType(SenderType.SYSTEM);
        notice.setContent(reason.startsWith("ML_")
                ? "Dạ, dịch vụ tư vấn tự động đang tạm thời gián đoạn. Shop đã chuyển yêu cầu của bạn đến nhân viên hỗ trợ ạ."
                : "Dạ, yêu cầu của bạn đã được chuyển đến nhân viên tư vấn. Bạn vui lòng chờ shop hỗ trợ nhé.");
        messages.saveAndFlush(notice);
        events.publishEvent(new StaffQueueChanged(conversationId, ConversationStatus.WAITING_AGENT));
    }

    public enum Outcome { COMMITTED, ALREADY_WAITING, STATE_SUPPRESSED, INVALID_SOURCE }

    public enum GuestOutcome { ACCEPTED, NOT_FOUND, INVALID_TRANSITION, CLOSED }

    private enum Transition { COMMITTED, ALREADY_WAITING, AGENT_ACTIVE, CLOSED }
}
