package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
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

    public MessageHistoryService(ConversationRepository conversations, MessageRepository messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public MessageHistoryResponse read(UUID conversationId, GuestPrincipal principal, long afterSeq, int pageSize) {
        if (afterSeq < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Invalid message history pagination");
        }
        if (principal == null || !conversations.existsByIdAndCustomerSessionId(conversationId, principal.sessionId())) {
            throw new ConversationNotFound();
        }

        var rows = messages.findOwnedHistoryPage(conversationId, principal.sessionId(), afterSeq, pageSize + 1);
        var page = rows.stream().limit(pageSize).map(CustomerMessageResponse::from).toList();
        String nextSeq = page.isEmpty() ? Long.toString(afterSeq) : page.getLast().sequenceNo();
        return new MessageHistoryResponse(page, nextSeq, rows.size() > pageSize);
    }

    static final class ConversationNotFound extends RuntimeException { }
}
