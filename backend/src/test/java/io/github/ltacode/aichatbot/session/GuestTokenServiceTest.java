package io.github.ltacode.aichatbot.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GuestTokenServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-25T01:02:03.123456789Z");
    private static final Instant CREATED_AT = Instant.parse("2026-11-25T01:02:03.123456Z");
    private static final String TOKEN = "A".repeat(43); // Synthetic credential used only for lookup tests.
    private static final String HASH = "0f007385b6f9d4b7eeb2748605afe1a984a0a3bfa3f014d09e2a784ce9e5cd1a";

    @Mock private CustomerSessionRepository sessions;
    @Mock private CustomerSession session;

    @Test
    void issuesAnOpaqueUnpaddedTokenWithExactExpiryWithoutPersisting() {
        var issued = service("PT5M").issue();

        assertThat(issued.rawToken().matches("[A-Za-z0-9_-]{43}")).isTrue();
        assertThat(Base64.getUrlDecoder().decode(issued.rawToken())).hasSize(32);
        assertThat(issued.tokenHash().matches("[0-9a-f]{64}")).isTrue();
        assertThat(issued.tokenHash().equals(GuestTokenService.hashToken(issued.rawToken()))).isTrue();
        assertThat(issued.createdAt()).isEqualTo(CREATED_AT);
        assertThat(issued.expiresAt()).isEqualTo(CREATED_AT.plusSeconds(300));
        verifyNoInteractions(sessions);
    }

    @Test
    void repeatedIssuanceProducesDistinctTokensInASmallSample() {
        var service = service("PT5M");
        assertThat(IntStream.range(0, 16).mapToObj(i -> service.issue().rawToken()).distinct().count()).isEqualTo(16);
        verifyNoInteractions(sessions);
    }

    @Test
    void hashesTheSameTextConsistentlyAndMatchesAnIndependentSha256Vector() {
        assertThat(GuestTokenService.hashToken("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(GuestTokenService.hashToken(TOKEN)).isEqualTo(HASH);
        assertThat(GuestTokenService.hashToken("B" + TOKEN.substring(1))).isNotEqualTo(HASH);
    }

    @Test
    void validatesAnUnexpiredSessionUsingOnlyTheDigest() {
        UUID id = UUID.randomUUID();
        when(sessions.findByPublicTokenHash(HASH)).thenReturn(Optional.of(session));
        when(session.getExpiresAt()).thenReturn(NOW.plusSeconds(1));
        when(session.getId()).thenReturn(id);

        assertThat(service("PT5M").validate(TOKEN)).contains(id);
        verify(sessions).findByPublicTokenHash(HASH);
        verifyNoMoreInteractions(sessions);
    }

    @Test
    void unknownWellFormedTokenDoesNotAuthenticate() {
        when(sessions.findByPublicTokenHash(HASH)).thenReturn(Optional.empty());
        assertThat(service("PT5M").validate(TOKEN)).isEmpty();
        verify(sessions).findByPublicTokenHash(HASH);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void boundGuestRequiresAnActiveCustomerLogin(boolean active) {
        UUID customer = UUID.randomUUID(), login = UUID.randomUUID(), guest = UUID.randomUUID();
        when(sessions.findByPublicTokenHash(HASH)).thenReturn(Optional.of(session));
        when(session.getExpiresAt()).thenReturn(NOW.plusSeconds(1));
        when(session.getCustomerId()).thenReturn(customer);
        when(session.getAccountSessionId()).thenReturn(login);
        when(sessions.accountSessionActive(login, customer)).thenReturn(active);
        if (active) when(session.getId()).thenReturn(guest);
        var result = service("PT5M").validateWithStatus(TOKEN);
        assertThat(result.sessionId()).isEqualTo(active ? Optional.of(guest) : Optional.empty());
        assertThat(result.expired()).isEqualTo(!active);
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0})
    void rejectsExpiredTokenIncludingAtTheExactBoundary(long nanosFromNow) {
        when(sessions.findByPublicTokenHash(HASH)).thenReturn(Optional.of(session));
        when(session.getExpiresAt()).thenReturn(NOW.plusNanos(nanosFromNow));
        assertThat(service("PT5M").validate(TOKEN)).isEmpty();
    }

    @Test
    void validatesImmediatelyBeforeExpirationEvenWithoutAnIssuanceTtl() {
        UUID id = UUID.randomUUID();
        when(sessions.findByPublicTokenHash(HASH)).thenReturn(Optional.of(session));
        when(session.getExpiresAt()).thenReturn(NOW.plusNanos(1));
        when(session.getId()).thenReturn(id);
        assertThat(service(null).validate(TOKEN)).contains(id);
    }

    @Test
    void rejectsASessionWithoutAnExpiration() {
        when(sessions.findByPublicTokenHash(HASH)).thenReturn(Optional.of(session));
        assertThat(service("PT5M").validate(TOKEN)).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("malformedCredentials")
    void rejectsMalformedCredentialsBeforeConsultingTheRepository(String credential) {
        assertThat(service("PT5M").validate(credential)).isEmpty();
        verifyNoInteractions(sessions);
    }

    static Stream<String> malformedCredentials() {
        return Stream.of(null, "", " ", "Guest " + TOKEN, TOKEN + "=", "+" + TOKEN.substring(1),
                TOKEN.substring(1), TOKEN.substring(1) + "B", "A".repeat(1024));
    }

    @Test
    void failsClosedWithASanitizedErrorWhenLookupIsUnavailable() {
        when(sessions.findByPublicTokenHash(HASH))
                .thenThrow(new DataAccessResourceFailureException("Repository detail intentionally omitted: " + HASH));
        assertThatThrownBy(() -> service("PT5M").validate(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Guest token validation unavailable")
                .hasNoCause();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "invalid", "PT0S", "-PT1S", "PT0.000000001S"})
    void rejectsInvalidConfiguredTtl(String configuredTtl) {
        assertThatThrownBy(() -> service(configuredTtl)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("chatbot.guest.ttl must");
    }

    @Test
    void doesNotExposeIssuedCredentialsInJsonOrDiagnosticStrings() throws Exception {
        var issued = service("PT5M").issue();
        String serialized = new ObjectMapper().findAndRegisterModules().writeValueAsString(issued);

        assertThat(serialized.contains(issued.rawToken()) || serialized.contains(issued.tokenHash())).isFalse();
        assertThat(serialized).contains("createdAt", "expiresAt").doesNotContain("rawToken", "tokenHash");
        assertThat(issued.toString()).isEqualTo("IssuedToken[redacted]");
    }

    @Test
    void springStartsWithoutATtlAndDisablesIssuance() {
        springContext("local").run(context -> {
            assertThat(context).hasSingleBean(GuestTokenService.class);
            assertThatThrownBy(() -> context.getBean(GuestTokenService.class).issue())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Set chatbot.guest.ttl before issuing guest tokens");
        });
    }

    @Test
    void localProfileLoadsApprovedTwoHourTtlFromApplicationConfig() {
        springContext("local")
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    assertThat(context.getEnvironment().getProperty("chatbot.guest.ttl")).isEqualTo("PT2H");
                    var issued = context.getBean(GuestTokenService.class).issue();
                    assertThat(Duration.between(issued.createdAt(), issued.expiresAt())).isEqualTo(Duration.ofHours(2));
                });
        verifyNoInteractions(sessions);
    }

    @Test
    void springRejectsAnInvalidTtlAtStartup() {
        springContext("local").withPropertyValues("chatbot.guest.ttl=PT0S").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseMessage(
                    "chatbot.guest.ttl must be positive with whole-microsecond precision");
        });
    }

    @Test
    void migrationProfileDoesNotLoadTheService() {
        springContext("local", "migration").run(context -> assertThat(context).doesNotHaveBean(GuestTokenService.class));
    }

    private ApplicationContextRunner springContext(String... profiles) {
        return new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().setActiveProfiles(profiles))
                .withBean(CustomerSessionRepository.class, () -> sessions)
                .withUserConfiguration(GuestTokenService.class);
    }

    private GuestTokenService service(String ttl) {
        return new GuestTokenService(sessions, Clock.fixed(NOW, ZoneOffset.UTC), ttl);
    }
}
