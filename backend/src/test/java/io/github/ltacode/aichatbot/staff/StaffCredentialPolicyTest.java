package io.github.ltacode.aichatbot.staff;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StaffCredentialPolicyTest {
    @Test
    void expiryUsesInclusiveBoundaryAndRestartDropsSessions() {
        var clock = new MutableClock();
        UUID id = UUID.randomUUID();
        var store = new StaffSessions(clock, 2, 2);
        var issued = store.issue(id);
        assertThat(issued.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(2)));
        assertThat(issued.token().matches("st_[A-Za-z0-9_-]{43}")).isTrue();
        assertThat(store.resolve("st_" + "A".repeat(43))).isNull();
        assertThat(store.resolve("A".repeat(43))).isNull();
        assertThat(new StaffSessions(clock, 2, 2).resolve(issued.token())).isNull();
        clock.now = issued.expiresAt().minusNanos(1);
        assertThat(store.resolve(issued.token())).isEqualTo(id);
        clock.now = issued.expiresAt();
        assertThat(store.resolve(issued.token())).isNull();
        clock.now = issued.expiresAt().plusSeconds(1);
        assertThat(store.resolve(issued.token())).isNull();
    }

    @Test
    void capsAndRevocationPreserveIndependentValidSessions() {
        var clock = new MutableClock();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var store = new StaffSessions(clock, 3, 2);
        var a = store.issue(first);
        var b = store.issue(first);
        assertThat(store.issue(first)).isNull();
        var c = store.issue(second);
        assertThat(store.issue(UUID.randomUUID())).isNull();
        store.revoke(a.token());
        assertThat(store.resolve(a.token())).isNull();
        assertThat(store.resolve(b.token())).isEqualTo(first);
        assertThat(store.resolve(c.token())).isEqualTo(second);
        store.revokeStaff(first);
        assertThat(store.resolve(b.token())).isNull();
        assertThat(store.resolve(c.token())).isEqualTo(second);
        clock.now = c.expiresAt();
        assertThat(store.issue(first)).isNotNull();
    }

    @Test
    void defaultRotationOnlyReplacesTheSameAccount() {
        var store = new StaffSessions(new MutableClock(), 2, 1);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var old = store.issue(first);
        var neighbor = store.issue(second);
        var rotated = store.issue(first);
        assertThat(store.resolve(old.token())).isNull();
        assertThat(store.resolve(rotated.token())).isEqualTo(first);
        assertThat(store.resolve(neighbor.token())).isEqualTo(second);
        assertThat(store.issue(UUID.randomUUID())).isNull();
    }

    @Test
    void concurrentIssuanceDoesNotOversubscribeCapacity() throws Exception {
        var store = new StaffSessions(new MutableClock(), 4, 3);
        UUID account = UUID.randomUUID();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            var tasks = new ArrayList<java.util.concurrent.Future<StaffSessions.Issued>>();
            for (int index = 0; index < 12; index++) {
                tasks.add(workers.submit(() -> {
                    if (!start.await(3, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture did not start");
                    return store.issue(account);
                }));
            }
            start.countDown();
            int issued = 0;
            for (var task : tasks) {
                var session = task.get(3, TimeUnit.SECONDS);
                if (session != null) {
                    assertThat(store.resolve(session.token())).isEqualTo(account);
                    issued++;
                }
            }
            assertThat(issued).isEqualTo(3);
            assertThat(store.issue(UUID.randomUUID())).isNotNull();
            assertThat(store.issue(UUID.randomUUID())).isNull();
        }
    }

    @Test
    void limitsUseFailedAccountAttemptsAndAllPeerAttemptsWithExpiry() {
        var clock = new MutableClock();
        var throttle = new StaffLoginThrottle(clock, new StaffSecuritySettings(10, 2, 6, 5, 4, 32));
        for (int index = 0; index < 5; index++) {
            try (var attempt = throttle.admit("peer-a", "unknown@example.invalid").attempt()) {
                assertThat(attempt).isNotNull();
                attempt.rejectCredentials();
            }
        }
        assertThat(throttle.admit("peer-b", "unknown@example.invalid").retryAfterSeconds()).isEqualTo(300);
        try (var permit = throttle.admit("peer-a", "other@example.invalid").attempt()) {
            assertThat(permit).isNotNull();
        }
        assertThat(throttle.admit("peer-a", "alternate@example.invalid").attempt()).isNull();
        clock.now = clock.now.plusSeconds(300);
        try (var permit = throttle.admit("peer-a", "unknown@example.invalid").attempt()) {
            assertThat(permit).isNotNull();
        }
    }

    @Test
    void concurrentVerificationReservesSlotsAndPendingFailures() throws Exception {
        var throttle = new StaffLoginThrottle(new MutableClock(), new StaffSecuritySettings(10, 2, 20, 2, 4, 32));
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            var tasks = new ArrayList<java.util.concurrent.Future<StaffLoginThrottle.Admission>>();
            for (int index = 0; index < 12; index++) {
                String peer = "peer-" + index;
                tasks.add(workers.submit(() -> {
                    if (!start.await(3, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture did not start");
                    return throttle.admit(peer, peer);
                }));
            }
            start.countDown();
            var admitted = new ArrayList<StaffLoginThrottle.Attempt>();
            for (var task : tasks) {
                var admission = task.get(3, TimeUnit.SECONDS);
                if (admission.attempt() != null) admitted.add(admission.attempt());
            }
            assertThat(admitted).hasSize(4);
            assertThat(throttle.admit("another", "another").retryAfterSeconds()).isOne();
            admitted.forEach(StaffLoginThrottle.Attempt::close);
        }
        try (var one = throttle.admit("p1", "same-account").attempt();
             var two = throttle.admit("p2", "same-account").attempt()) {
            assertThat(one).isNotNull();
            assertThat(two).isNotNull();
            assertThat(throttle.admit("p3", "same-account").attempt()).isNull();
        }
    }

    @Test
    void capacityDeniesNewKeysAndRemovesOnlyExpiredWindows() {
        var clock = new MutableClock();
        var throttle = new StaffLoginThrottle(clock, new StaffSecuritySettings(10, 2, 20, 5, 4, 2));
        try (var permit = throttle.admit("peer", "email").attempt()) {
            assertThat(permit).isNotNull();
        }
        assertThat(throttle.admit("peer", "new-email").attempt()).isNull();
        assertThat(throttle.admit("new-peer", "email").attempt()).isNull();
        clock.now = clock.now.plusSeconds(300);
        try (var permit = throttle.admit("new-peer", "new-email").attempt()) {
            assertThat(permit).isNotNull();
        }
    }

    @Test
    void normalizesOnlyEmailAndCountsPasswordUtf8BytesExactly() {
        assertThat(StaffAuthentication.normalizedEmail(" Alice@Example.INVALID ")).isEqualTo("alice@example.invalid");
        assertThat(StaffAuthentication.normalizedEmail("à@example.invalid")).isNull();
        assertThat(StaffAuthentication.normalizedEmail("alice@example.invalid\nother")).isNull();
        assertThat(StaffAuthentication.normalizedEmail("a".repeat(256) + "@example.invalid")).isNull();
        assertThat(StaffAuthentication.validPassword("  Việt 🔑  ")).isTrue();
        assertThat(StaffAuthentication.validPassword("🔑".repeat(256))).isTrue();
        assertThat(StaffAuthentication.validPassword("🔑".repeat(257))).isFalse();
        assertThat(StaffAuthentication.validPassword("")).isFalse();
        assertThat(StaffAuthentication.validPassword("\ud800")).isFalse();
    }

    static final class MutableClock extends Clock {
        volatile Instant now = Instant.parse("2026-11-30T00:00:00Z");

        @Override
        public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() { return now; }
    }
}
