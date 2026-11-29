package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonWriteFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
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
        this.canonicalJson = mapper.writer()
                .without(SerializationFeature.INDENT_OUTPUT, SerializationFeature.WRAP_ROOT_VALUE)
                .with(JsonWriteFeature.WRITE_HEX_UPPER_CASE)
                .withoutFeatures(JsonWriteFeature.ESCAPE_NON_ASCII, JsonWriteFeature.ESCAPE_FORWARD_SLASHES);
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
        try {
            byte[] canonical = canonicalJson.writeValueAsString(Map.of("content", content)).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (JsonProcessingException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Customer message payload hash unavailable");
        }
    }

    static final class ConversationNotFound extends RuntimeException { }
    static final class ConversationClosed extends RuntimeException { }
    static final class IdempotencyConflict extends RuntimeException { }
    static final class InvalidStoredPayload extends RuntimeException { }

    public record SendResult(CustomerMessageResponse message, boolean created) { }
}
