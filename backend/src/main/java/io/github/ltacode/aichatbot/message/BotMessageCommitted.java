package io.github.ltacode.aichatbot.message;

import java.util.UUID;

/** Internal notification published after the BOT row commits. */
public record BotMessageCommitted(UUID messageId, UUID conversationId, long sequenceNo) { }
