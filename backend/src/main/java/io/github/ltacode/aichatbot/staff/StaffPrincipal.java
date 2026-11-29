package io.github.ltacode.aichatbot.staff;

import java.util.Objects;
import java.util.UUID;

public record StaffPrincipal(UUID staffId, String email, StaffRole role) {
    public StaffPrincipal {
        Objects.requireNonNull(staffId);
        Objects.requireNonNull(email);
        Objects.requireNonNull(role);
    }

    @Override
    public String toString() {
        return "StaffPrincipal[staffId=" + staffId + ", role=" + role + "]";
    }
}
