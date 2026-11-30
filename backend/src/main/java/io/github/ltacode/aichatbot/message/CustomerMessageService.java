package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
public class CustomerMessageService {
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ApplicationEventPublisher events;
    private final ObjectWriter canonicalJson;

    public CustomerMessageService(ConversationRepository conversations, MessageRepository messages, ObjectMapper mapper,
                                  ApplicationEventPublisher events) {
        this.conversations = conversations;
        this.messages = messages;
        this.events = events;
        this.canonicalJson = MessagePayloadHash.writer(mapper);
    }

    @Transactional(timeout = 5, isolation = Isolation.READ_COMMITTED)
    public SendResult send(UUID conversationId, GuestPrincipal principal, CustomerMessageRequest request) {
        if (principal == null) {
            throw new ConversationNotFound();
        }
        String hash = payloadHash(request.content());
        UUID sessionId = principal.sessionId();
        var locked = conversations.lockOwnedForSend(conversationId, sessionId).orElseThrow(ConversationNotFound::new);
        var existing = messages.findByConversationIdAndClientMessageId(conversationId, request.clientMessageId());
        if (existing.isPresent()) {
            return replay(existing.get(), request.content(), hash);
        }
        ConversationStatus state = ConversationStatus.valueOf(locked.getStatus());
        if (state == ConversationStatus.CLOSED) {
            throw new ConversationClosed();
        }

        long sequence = Math.incrementExact(locked.getLastMessageSeq());
        if (conversations.updateOwnedMessageSequence(conversationId, sessionId, sequence) != 1) {
            throw new IllegalStateException("Message counter update failed");
        }
        Message message = new Message();
        message.setConversationId(conversationId);
        message.setClientMessageId(request.clientMessageId());
        message.setSequenceNo(sequence);
        message.setSenderType(SenderType.CUSTOMER);
        message.setContent(request.content());
        message.setRequestPayloadHash(hash);

        CustomerMessageResponse response = CustomerMessageResponse.from(messages.save(message));
        events.publishEvent(new CustomerMessageStored(response.messageId(), conversationId, sequence));
        if (state == ConversationStatus.BOT_ACTIVE) {
            events.publishEvent(new CustomerMessageCommitted(response.messageId()));
        }
        return new SendResult(response, true);
    }

    private SendResult replay(Message message, String content, String hash) {
        if (message.getSenderType() != SenderType.CUSTOMER || message.getSenderStaffUserId() != null) {
            throw new IdempotencyConflict();
        }
        String storedContent = message.getContent();
        String storedHash = message.getRequestPayloadHash();
        if (storedContent == null || storedHash == null || !storedHash.equals(payloadHash(storedContent))) {
            throw new InvalidStoredPayload();
        }
        if (!storedHash.equals(hash) || !storedContent.equals(content)) {
            throw new IdempotencyConflict();
        }
        return new SendResult(CustomerMessageResponse.from(message), false);
    }

    private String payloadHash(String content) {
        return MessagePayloadHash.hash(canonicalJson, content);
    }

    static final class ConversationNotFound extends RuntimeException { }
    static final class ConversationClosed extends RuntimeException { }
    static final class IdempotencyConflict extends RuntimeException { }
    static final class InvalidStoredPayload extends RuntimeException { }

    public record SendResult(CustomerMessageResponse message, boolean created) { }
}
