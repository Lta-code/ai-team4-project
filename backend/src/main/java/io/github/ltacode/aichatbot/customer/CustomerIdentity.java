package io.github.ltacode.aichatbot.customer;

import java.util.UUID;

/** Display identity only; conversation and customer UUIDs remain the actual identifiers. */
public record CustomerIdentity(UUID id, String fullName, String username) { }
