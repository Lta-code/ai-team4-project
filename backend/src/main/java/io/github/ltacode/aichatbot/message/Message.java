package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "replied_to_message_id", nullable = true)
    private UUID repliedToMessageId;

    @Column(name = "client_message_id", nullable = false)
    private UUID clientMessageId;

    @Column(name = "sequence_no", nullable = false)
    private Long sequenceNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "sender_type", nullable = false, length = 16)
    private SenderType senderType;

    @Column(name = "sender_staff_user_id", nullable = true)
    private UUID senderStaffUserId;

    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;

    @JsonIgnore
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_metadata", columnDefinition = "jsonb", updatable = false)
    private com.fasterxml.jackson.databind.JsonNode responseMetadata;

    public com.fasterxml.jackson.databind.JsonNode getResponseMetadata() { return responseMetadata; }
    public void setResponseMetadata(com.fasterxml.jackson.databind.JsonNode metadata) {
        responseMetadata = metadata == null ? null : metadata.deepCopy();
    }

    @JsonIgnore
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "request_payload_hash", nullable = true, length = 64)
    private String requestPayloadHash;

    @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone")
    private Instant createdAt;

    public Message() {
    }

    @PrePersist
    void initializeTimestamps() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (createdAt == null) createdAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public void setConversationId(UUID conversationId) {
        this.conversationId = conversationId;
    }

    public UUID getRepliedToMessageId() {
        return repliedToMessageId;
    }

    public void setRepliedToMessageId(UUID repliedToMessageId) {
        this.repliedToMessageId = repliedToMessageId;
    }

    public UUID getClientMessageId() {
        return clientMessageId;
    }

    public void setClientMessageId(UUID clientMessageId) {
        this.clientMessageId = clientMessageId;
    }

    public Long getSequenceNo() {
        return sequenceNo;
    }

    public void setSequenceNo(Long sequenceNo) {
        this.sequenceNo = sequenceNo;
    }

    public SenderType getSenderType() {
        return senderType;
    }

    public void setSenderType(SenderType senderType) {
        this.senderType = senderType;
    }

    public UUID getSenderStaffUserId() {
        return senderStaffUserId;
    }

    public void setSenderStaffUserId(UUID senderStaffUserId) {
        this.senderStaffUserId = senderStaffUserId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getRequestPayloadHash() {
        return requestPayloadHash;
    }

    public void setRequestPayloadHash(String requestPayloadHash) {
        this.requestPayloadHash = requestPayloadHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
