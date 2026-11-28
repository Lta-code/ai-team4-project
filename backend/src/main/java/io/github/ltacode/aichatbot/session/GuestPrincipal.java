package io.github.ltacode.aichatbot.session;

import java.util.Objects;
import java.util.UUID;

public record GuestPrincipal(UUID sessionId) {
    public static final String REQUEST_ATTRIBUTE = "io.github.ltacode.aichatbot.guestPrincipal";

    public GuestPrincipal {
        Objects.requireNonNull(sessionId, "sessionId");
    }

    @Override
    public String toString() {
        return "GuestPrincipal[authenticated]";
    }
}
