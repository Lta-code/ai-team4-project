package io.github.ltacode.aichatbot.message;

import java.util.UUID;

/** A newly stored customer message. Consume only after its transaction commits. */
public record CustomerMessageStored(UUID messageId, UUID conversationId, long sequenceNo) { }
