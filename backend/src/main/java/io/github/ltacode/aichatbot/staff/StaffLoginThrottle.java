package io.github.ltacode.aichatbot.staff;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

final class StaffLoginThrottle {
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private final Clock clock;
    private final StaffSecuritySettings settings;
    private final Map<String, Window> peers = new HashMap<>();
    private final Map<String, Window> accounts = new HashMap<>();
    private int activeVerifications;

    StaffLoginThrottle(Clock clock, StaffSecuritySettings settings) {
        this.clock = clock;
        this.settings = settings;
    }

    synchronized Admission admit(String peer, String email) {
        Instant now = clock.instant();
        peers.values().removeIf(window -> !now.isBefore(window.endsAt));
        accounts.values().removeIf(window -> !now.isBefore(window.endsAt));
        if (!peers.containsKey(peer) && atCapacity()) {
            return deniedCapacity(now);
        }
        Window fromPeer = peers.computeIfAbsent(peer, ignored -> new Window(now.plus(WINDOW)));
        if (fromPeer.attempts >= settings.attemptsPerIp()) {
            return new Admission(null, seconds(now, fromPeer.endsAt));
        }
        fromPeer.attempts++;

        Window account = accounts.get(email);
        if (account != null && account.attempts + account.reserved >= settings.failuresPerAccount()) {
            return new Admission(null, seconds(now, account.endsAt));
        }
        if (activeVerifications >= settings.concurrentVerifications()) {
            return new Admission(null, 1);
        }
        if (account == null) {
            if (atCapacity()) {
                return deniedCapacity(now);
            }
            account = new Window(now.plus(WINDOW));
            accounts.put(email, account);
        }
        account.reserved++;
        activeVerifications++;
        return new Admission(new Attempt(account), 0);
    }

    private boolean atCapacity() {
        return peers.size() + accounts.size() >= settings.throttleCapacity();
    }

    private Admission deniedCapacity(Instant now) {
        Instant next = Stream.concat(peers.values().stream(), accounts.values().stream()).map(window -> window.endsAt)
                .min(Instant::compareTo).orElse(now);
        return new Admission(null, seconds(now, next));
    }

    private static long seconds(Instant now, Instant end) {
        return Math.max(1, (Duration.between(now, end).toMillis() + 999) / 1000);
    }

    record Admission(Attempt attempt, long retryAfterSeconds) { }

    final class Attempt implements AutoCloseable {
        private final Window account;
        private boolean failed;
        private boolean closed;

        private Attempt(Window account) {
            this.account = account;
        }

        void rejectCredentials() {
            failed = true;
        }

        @Override
        public void close() {
            synchronized (StaffLoginThrottle.this) {
                if (!closed) {
                    closed = true;
                    account.reserved--;
                    activeVerifications--;
                    if (failed) {
                        account.attempts++;
                    }
                }
            }
        }
    }

    private static final class Window {
        private final Instant endsAt;
        private int attempts;
        private int reserved;

        private Window(Instant endsAt) {
            this.endsAt = endsAt;
        }
    }
}
