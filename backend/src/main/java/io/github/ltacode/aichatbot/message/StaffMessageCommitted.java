package io.github.ltacode.aichatbot.message;

import java.util.UUID;

/** Internal notification published after the STAFF message commits. */
public record StaffMessageCommitted(UUID messageId, UUID conversationId, long sequenceNo) { }
