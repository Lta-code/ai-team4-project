package io.github.ltacode.aichatbot.handoff;

import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.util.UUID;

/** Invalidation only: recipients fetch the queue through the existing authorized REST API. */
public record StaffQueueChanged(UUID conversationId, ConversationStatus status) { }
