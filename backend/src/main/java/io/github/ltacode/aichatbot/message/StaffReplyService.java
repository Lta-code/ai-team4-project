package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.staff.StaffAccountLock;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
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
class StaffReplyService {
    private static final Logger LOG = LoggerFactory.getLogger(StaffReplyService.class);
    private final StaffAccountLock accounts;
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ObjectWriter canonicalJson;
    private final ApplicationEventPublisher events;

    StaffReplyService(StaffAccountLock accounts, ConversationRepository conversations, MessageRepository messages,
                      ObjectMapper mapper, ApplicationEventPublisher events) {
        this.accounts = accounts;
        this.conversations = conversations;
        this.messages = messages;
        this.canonicalJson = MessagePayloadHash.writer(mapper);
        this.events = events;
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public Result send(UUID conversationId, StaffPrincipal principal, CustomerMessageRequest request) {
        return sendOrReplay(conversationId, principal, request, false);
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public Result recoverReplay(UUID conversationId, StaffPrincipal principal, CustomerMessageRequest request) {
        return sendOrReplay(conversationId, principal, request, true);
    }

    private Result sendOrReplay(UUID conversationId, StaffPrincipal principal, CustomerMessageRequest request,
                                boolean replayOnly) {
        if (principal == null) {
            throw new Rejected(Reason.UNAUTHENTICATED);
        }
        String hash = MessagePayloadHash.hash(canonicalJson, request.content());
        UUID staffId = principal.staffId();
        switch (accounts.lock(staffId)) {
            case STAFF -> { }
            case UNAUTHENTICATED -> throw new Rejected(Reason.UNAUTHENTICATED);
            case FORBIDDEN -> throw new Rejected(Reason.FORBIDDEN);
        }
        var locked = conversations.lockForStaffSend(conversationId).orElseThrow(() -> new Rejected(Reason.NOT_FOUND));
        if (!staffId.equals(locked.getAssignedStaffId())) {
            throw new Rejected(Reason.FORBIDDEN);
        }
        if (ConversationStatus.CLOSED.name().equals(locked.getStatus())) {
            throw new Rejected(Reason.CLOSED);
        }
        if (!ConversationStatus.AGENT_ACTIVE.name().equals(locked.getStatus())) {
            throw new Rejected(Reason.FORBIDDEN);
        }

        var stored = messages.findByConversationIdAndClientMessageId(conversationId, request.clientMessageId());
        if (stored.isPresent()) {
            return replay(stored.get(), staffId, request.content(), hash);
        }
        if (replayOnly) {
            throw new Rejected(Reason.CONFLICT);
        }

        long sequence = Math.incrementExact(locked.getLastMessageSeq());
        if (conversations.updateStaffMessageSequence(conversationId, staffId, sequence) != 1) {
            throw new IllegalStateException("Staff message counter update failed");
        }
        var row = new Message();
        row.setConversationId(conversationId);
        row.setClientMessageId(request.clientMessageId());
        row.setSequenceNo(sequence);
        row.setSenderType(SenderType.STAFF);
        row.setSenderStaffUserId(staffId);
        row.setContent(request.content());
        row.setRequestPayloadHash(hash);

        var response = CustomerMessageResponse.from(messages.saveAndFlush(row));
        notifyAfterCommit(new StaffMessageCommitted(response.messageId(), conversationId, sequence));
        return new Result(response, true);
    }

    private Result replay(Message row, UUID staffId, String content, String hash) {
        if (row.getSenderType() != SenderType.STAFF || !staffId.equals(row.getSenderStaffUserId())) {
            throw new Rejected(Reason.CONFLICT);
        }
        String storedContent = row.getContent();
        String storedHash = row.getRequestPayloadHash();
        if (storedContent == null || storedHash == null || !storedHash.equals(MessagePayloadHash.hash(canonicalJson, storedContent))) {
            throw new IllegalStateException("Invalid stored staff message payload metadata");
        }
        if (!hash.equals(storedHash) || !content.equals(storedContent)) {
            throw new Rejected(Reason.CONFLICT);
        }
        return new Result(CustomerMessageResponse.from(row), false);
    }

    private void notifyAfterCommit(StaffMessageCommitted event) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    events.publishEvent(event);
                } catch (RuntimeException failure) {
                    LOG.warn("Staff message notification failed messageId={}", event.messageId());
                }
            }
        });
    }

    record Result(CustomerMessageResponse message, boolean created) { }

    enum Reason { UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, CLOSED, CONFLICT }

    static final class Rejected extends RuntimeException {
        final Reason reason;

        Rejected(Reason reason) {
            this.reason = reason;
        }
    }
}
