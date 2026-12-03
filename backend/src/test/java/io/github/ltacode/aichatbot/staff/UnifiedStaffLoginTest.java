package io.github.ltacode.aichatbot.staff;

import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class UnifiedStaffLoginTest {
    private final StaffAuthentication authentication = mock(StaffAuthentication.class);
    private final Clock clock = Clock.systemUTC();
    private final StaffSessions sessions = new StaffSessions(clock, 10, 1);
    private final StaffLoginThrottle throttle = new StaffLoginThrottle(clock, new StaffSecuritySettings(10, 1, 20, 2, 4, 100));
    private final UnifiedStaffLogin unified = new UnifiedStaffLogin(authentication, sessions, throttle);
    private final String email = "internal@example.test";

    @Test void switchRevokesOnlyAfterValidCredentialsAndUsesTheExistingSessionStore() {
        var old = sessions.issue(UUID.randomUUID());
        var identity = new StaffPrincipal(UUID.randomUUID(), email, StaffRole.ADMIN);
        when(authentication.verify(email, "correct")).thenReturn(identity);
        Runnable revokeCustomer = mock(Runnable.class);
        assertThatThrownBy(() -> unified.login("local", email, "incorrect", old.token(), revokeCustomer))
                .isInstanceOf(UnifiedStaffLogin.Rejected.class);
        assertThat(sessions.resolve(old.token())).isNotNull();
        verifyNoInteractions(revokeCustomer);

        var result = unified.login("local", email.toUpperCase(java.util.Locale.ROOT), "correct", old.token(), revokeCustomer);
        assertThat(result.role()).isEqualTo(StaffRole.ADMIN);
        assertThat(sessions.resolve(result.accessToken())).isEqualTo(identity.staffId());
        assertThat(sessions.resolve(old.token())).isNull();
        verify(revokeCustomer).run();
    }

    @Test void failedCustomerRevocationDiscardsNewBearerAndLeavesPreviousDifferentAccount() {
        var sessions = new StaffSessions(clock, 2, 2);
        var unified = new UnifiedStaffLogin(authentication, sessions, throttle);
        var old = sessions.issue(UUID.randomUUID());
        UUID newId = UUID.randomUUID();
        when(authentication.verify(email, "correct")).thenReturn(new StaffPrincipal(newId, email, StaffRole.STAFF));
        assertThatThrownBy(() -> unified.login("local", email, "correct", old.token(), () -> { throw new IllegalStateException(); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(sessions.resolve(old.token())).isNotNull();
        // The old session occupies one slot. The other must have been released.
        assertThat(sessions.issue(newId)).isNotNull();
    }

    @Test void sharesTheLegacyStaffFailureWindow() {
        try (var legacy = throttle.admit("local", email).attempt()) { legacy.rejectCredentials(); }
        assertThatThrownBy(() -> unified.login("local", email, "incorrect", null, () -> {}))
                .isInstanceOf(UnifiedStaffLogin.Rejected.class);
        assertThatThrownBy(() -> unified.login("local", email, "incorrect", null, () -> {}))
                .isInstanceOf(UnifiedStaffLogin.Limited.class);
        verify(authentication).verify(email, "incorrect");
    }
}
