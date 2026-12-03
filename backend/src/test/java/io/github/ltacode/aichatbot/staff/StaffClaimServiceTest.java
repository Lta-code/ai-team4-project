package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.handoff.HandoffEvent;
import io.github.ltacode.aichatbot.handoff.HandoffEventRepository;
import io.github.ltacode.aichatbot.handoff.HandoffEventType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import io.github.ltacode.aichatbot.handoff.StaffQueueChanged;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StaffClaimServiceTest {
    private static final UUID CONVERSATION = UUID.fromString("00000001-1111-4111-8111-000000000001");
    private static final UUID STAFF_ID = UUID.fromString("00000002-1111-4111-8111-000000000002");
    private static final StaffPrincipal STAFF = new StaffPrincipal(STAFF_ID, "staff@example.invalid", StaffRole.STAFF);

    @Mock private JdbcClient db;
    @Mock private ConversationRepository conversations;
    @Mock private HandoffEventRepository audit;
    @Mock private ApplicationEventPublisher events;
    @Mock private StaffAccountLock accounts;
    @Mock private JdbcClient.MappedQuerySpec<Instant> updateResult;

    @Test
    void waitingUnassignedClaimAssignsTheCallerAndRecordsOneAudit() {
        var createdAt = Instant.parse("2026-01-01T00:00:00Z");
        var updatedAt = createdAt.plusSeconds(10);
        var waiting = lockedState(ConversationStatus.WAITING_AGENT);
        when(waiting.getCreatedAt()).thenReturn(createdAt);
        when(waiting.getLastMessageSeq()).thenReturn(7L);
        var update = mock(JdbcClient.StatementSpec.class);
        when(db.sql(anyString())).thenReturn(update);
        when(update.param("staffId", STAFF_ID)).thenReturn(update);
        when(update.param("id", CONVERSATION)).thenReturn(update);
        when(update.query(ArgumentMatchers.<RowMapper<Instant>>any())).thenReturn(updateResult);
        when(updateResult.single()).thenReturn(updatedAt);
        var service = new StaffClaimService(db, conversations, audit, accounts, events);

        var result = service.claim(CONVERSATION, STAFF);

        assertThat(result.outcome()).isEqualTo(StaffClaimService.Outcome.CLAIMED);
        assertThat(result.claim()).isEqualTo(new StaffClaimService.Claim(CONVERSATION, ConversationStatus.AGENT_ACTIVE,
                "7", true, createdAt, updatedAt, STAFF_ID));
        verify(updateResult).single();
        verify(db).sql(anyString());
        verify(conversations).lockForStaffClaim(CONVERSATION);
        var event = ArgumentCaptor.forClass(HandoffEvent.class);
        verify(audit).saveAndFlush(event.capture());
        assertThat(event.getValue().getConversationId()).isEqualTo(CONVERSATION);
        assertThat(event.getValue().getStaffUserId()).isEqualTo(STAFF_ID);
        assertThat(event.getValue().getEventType()).isEqualTo(HandoffEventType.CLAIMED);
        assertThat(event.getValue().getReason()).isEqualTo("STAFF_CLAIM");
        verifyNoMoreInteractions(db, conversations, audit);
        verify(events).publishEvent(new StaffQueueChanged(CONVERSATION, ConversationStatus.AGENT_ACTIVE));
    }

    @ParameterizedTest
    @EnumSource(value = ConversationStatus.class, names = {"BOT_ACTIVE", "AGENT_ACTIVE", "CLOSED"})
    void rejectsClaimOutsideWaitingWithoutChangingConversation(ConversationStatus status) {
        lockedState(status);

        assertClaimConflictWithoutWrites();
    }

    @Test
    void refusesToOverwriteAnAssigneeOnAWaitingSnapshot() {
        var waiting = lockedState(ConversationStatus.WAITING_AGENT);
        when(waiting.getAssignedStaffId()).thenReturn(UUID.fromString("00000003-1111-4111-8111-000000000003"));

        assertClaimConflictWithoutWrites();
    }

    private ConversationRepository.ClaimState lockedState(ConversationStatus status) {
        var snapshot = mock(ConversationRepository.ClaimState.class);
        when(snapshot.getStatus()).thenReturn(status.name());
        when(accounts.lock(STAFF_ID)).thenReturn(StaffAccountLock.Access.STAFF);
        when(conversations.lockForStaffClaim(CONVERSATION)).thenReturn(Optional.of(snapshot));
        return snapshot;
    }

    private void assertClaimConflictWithoutWrites() {
        var service = new StaffClaimService(db, conversations, audit, accounts, events);
        var result = service.claim(CONVERSATION, STAFF);

        assertThat(result.outcome()).isEqualTo(StaffClaimService.Outcome.CONFLICT);
        assertThat(result.claim()).isNull();
        verify(conversations).lockForStaffClaim(CONVERSATION);
        verifyNoMoreInteractions(conversations);
        verifyNoInteractions(db, audit, events);
    }
}
