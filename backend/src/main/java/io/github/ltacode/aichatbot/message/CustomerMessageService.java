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
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
public class CustomerMessageService {
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ObjectWriter canonicalJson;

    public CustomerMessageService(ConversationRepository conversations, MessageRepository messages, ObjectMapper mapper) {
        this.conversations = conversations;
        this.messages = messages;
        this.canonicalJson = mapper.writer()
                .without(SerializationFeature.INDENT_OUTPUT, SerializationFeature.WRAP_ROOT_VALUE)
                .with(JsonWriteFeature.WRITE_HEX_UPPER_CASE)
                .withoutFeatures(JsonWriteFeature.ESCAPE_NON_ASCII, JsonWriteFeature.ESCAPE_FORWARD_SLASHES);
    }

    @Transactional(timeout = 5)
    public CustomerMessageResponse send(UUID conversationId, GuestPrincipal principal, CustomerMessageRequest request) {
        if (principal == null) {
            throw new ConversationNotFound();
        }
        String hash = payloadHash(request.content());
        UUID sessionId = principal.sessionId();
        var locked = conversations.lockOwnedForSend(conversationId, sessionId).orElseThrow(ConversationNotFound::new);
        if (ConversationStatus.valueOf(locked.getStatus()) == ConversationStatus.CLOSED) {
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

        return CustomerMessageResponse.from(messages.save(message));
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
}
