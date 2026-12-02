package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.staff.StaffConversationAccess;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.staff.StaffRole;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
public class MessageHistoryService {
    static final int DEFAULT_PAGE_SIZE = 50;
    static final int MAX_PAGE_SIZE = 100;

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final StaffConversationAccess staffAccess;
    private io.github.ltacode.aichatbot.customer.CustomerIdentityQuery identities;

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    void customerIdentity(io.github.ltacode.aichatbot.customer.CustomerIdentityQuery query) { identities=query; }

    public MessageHistoryService(ConversationRepository conversations, MessageRepository messages, StaffConversationAccess staffAccess) {
        this.conversations = conversations;
        this.messages = messages;
        this.staffAccess = staffAccess;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public MessageHistoryResponse read(UUID conversationId, GuestPrincipal principal, long afterSeq, int pageSize) {
        if (afterSeq < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Invalid message history pagination");
        }
        if (principal == null) {
            throw new ConversationNotFound();
        }
        String status = conversations.findOwnedStatus(conversationId, principal.sessionId()).orElseThrow(ConversationNotFound::new);
        var rows = messages.findOwnedHistoryPage(conversationId, principal.sessionId(), afterSeq, pageSize + 1);
        return page(rows, afterSeq, pageSize, status);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public MessageHistoryResponse readStaff(UUID conversationId, StaffPrincipal principal, long afterSeq, int pageSize) {
        if (afterSeq < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Invalid message history pagination");
        }
        if (principal == null || principal.role() != StaffRole.STAFF
                || !staffAccess.canAccessAssignedActive(conversationId, principal)) {
            throw new StaffHistoryForbidden();
        }
        var result=page(messages.findAssignedHistoryPage(conversationId, principal.staffId(), afterSeq, pageSize + 1),
                afterSeq, pageSize, "AGENT_ACTIVE");
        return new MessageHistoryResponse(result.messages(),result.nextSeq(),result.hasMore(),result.status(),
                identities==null ? null : identities.forConversation(conversationId));
    }

    private MessageHistoryResponse page(List<Message> rows, long afterSeq, int pageSize, String status) {
        var page = rows.stream().limit(pageSize).map(CustomerMessageResponse::from).toList();
        String nextSeq = page.isEmpty() ? Long.toString(afterSeq) : page.getLast().sequenceNo();
        return new MessageHistoryResponse(page, nextSeq, rows.size() > pageSize, status);
    }

    static final class ConversationNotFound extends RuntimeException { }
    static final class StaffHistoryForbidden extends RuntimeException { }
}
