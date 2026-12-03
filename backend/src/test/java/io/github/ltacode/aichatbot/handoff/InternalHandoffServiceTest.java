package io.github.ltacode.aichatbot.handoff;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import io.github.ltacode.aichatbot.handoff.StaffQueueChanged;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalHandoffServiceTest {
    private static final UUID CONVERSATION = UUID.fromString("00000001-1111-4111-8111-000000000001");
    private static final UUID CUSTOMER_MESSAGE = UUID.fromString("00000002-1111-4111-8111-000000000002");
    private static final GuestPrincipal OWNER = new GuestPrincipal(
            UUID.fromString("00000003-1111-4111-8111-000000000003"));

    @Mock private ConversationRepository conversations;
    @Mock private MessageRepository messages;
    @Mock private HandoffEventRepository audit;
    @Mock private ApplicationEventPublisher events;

    @Test
    void guestHandoffThenWaitingReplayRequestsOnlyOneTransitionAndAudit() {
        var bot = lockedGuestState(ConversationStatus.BOT_ACTIVE);
        var waiting = lockedGuestState(ConversationStatus.WAITING_AGENT);
        when(conversations.lockOwnedForSend(CONVERSATION, OWNER.sessionId()))
                .thenReturn(Optional.of(bot)).thenReturn(Optional.of(waiting));
        when(conversations.moveBotActiveToWaiting(CONVERSATION)).thenReturn(1);
        when(conversations.updateOwnedMessageSequence(CONVERSATION, OWNER.sessionId(), 1)).thenReturn(1);
        var service = new InternalHandoffService(conversations, messages, audit, events);

        assertThat(service.requestGuest(CONVERSATION, OWNER)).isEqualTo(InternalHandoffService.GuestOutcome.ACCEPTED);
        assertThat(service.requestGuest(CONVERSATION, OWNER)).isEqualTo(InternalHandoffService.GuestOutcome.ACCEPTED);

        verify(conversations, times(2)).lockOwnedForSend(CONVERSATION, OWNER.sessionId());
        verify(conversations).moveBotActiveToWaiting(CONVERSATION);
        verify(conversations).updateOwnedMessageSequence(CONVERSATION, OWNER.sessionId(), 1);
        verifyRequestedAudit("GUEST_REQUEST");
        verifyNoMoreInteractions(conversations);
        verifySystemNotice();
        verify(events).publishEvent(new StaffQueueChanged(CONVERSATION, ConversationStatus.WAITING_AGENT));
        verifyNoMoreInteractions(events);
    }

    @Test
    void internalHandoffFromAValidCustomerMessageRequestsOneTransitionAndAudit() {
        var bot = mock(ConversationRepository.BotSendState.class);
        when(bot.getStatus()).thenReturn(ConversationStatus.BOT_ACTIVE.name());
        when(bot.getSessionId()).thenReturn(OWNER.sessionId());
        when(conversations.lockForBotReply(CONVERSATION)).thenReturn(Optional.of(bot));
        when(messages.existsByIdAndConversationIdAndSenderType(CUSTOMER_MESSAGE, CONVERSATION, SenderType.CUSTOMER))
                .thenReturn(true);
        when(conversations.moveBotActiveToWaiting(CONVERSATION)).thenReturn(1);
        when(conversations.updateOwnedMessageSequence(CONVERSATION, OWNER.sessionId(), 1)).thenReturn(1);
        var service = new InternalHandoffService(conversations, messages, audit, events);

        assertThat(service.request(CONVERSATION, CUSTOMER_MESSAGE, "PRE_ML_HUMAN_SUPPORT_REQUESTED"))
                .isEqualTo(InternalHandoffService.Outcome.COMMITTED);

        verify(conversations).lockForBotReply(CONVERSATION);
        verify(conversations).moveBotActiveToWaiting(CONVERSATION);
        verify(conversations).updateOwnedMessageSequence(CONVERSATION, OWNER.sessionId(), 1);
        verify(messages).existsByIdAndConversationIdAndSenderType(CUSTOMER_MESSAGE, CONVERSATION, SenderType.CUSTOMER);
        verifyRequestedAudit("PRE_ML_HUMAN_SUPPORT_REQUESTED");
        verifySystemNotice();
        verify(events).publishEvent(new StaffQueueChanged(CONVERSATION, ConversationStatus.WAITING_AGENT));
        verifyNoMoreInteractions(events);
        verifyNoMoreInteractions(conversations, messages);
    }

    @ParameterizedTest
    @CsvSource({"AGENT_ACTIVE,INVALID_TRANSITION", "CLOSED,CLOSED"})
    void rejectsGuestHandoffOutsideBotOrWaitingWithoutWrites(ConversationStatus state,
                                                             InternalHandoffService.GuestOutcome outcome) {
        var snapshot = lockedGuestState(state);
        when(conversations.lockOwnedForSend(CONVERSATION, OWNER.sessionId())).thenReturn(Optional.of(snapshot));
        var service = new InternalHandoffService(conversations, messages, audit, events);

        assertThat(service.requestGuest(CONVERSATION, OWNER)).isEqualTo(outcome);

        verify(conversations).lockOwnedForSend(CONVERSATION, OWNER.sessionId());
        verifyNoMoreInteractions(conversations);
        verifyNoInteractions(messages, audit, events);
    }

    private static ConversationRepository.SendState lockedGuestState(ConversationStatus status) {
        var state = mock(ConversationRepository.SendState.class);
        when(state.getStatus()).thenReturn(status.name());
        return state;
    }

    private void verifyRequestedAudit(String reason) {
        var event = ArgumentCaptor.forClass(HandoffEvent.class);
        verify(audit).saveAndFlush(event.capture());
        assertThat(event.getValue().getConversationId()).isEqualTo(CONVERSATION);
        assertThat(event.getValue().getEventType()).isEqualTo(HandoffEventType.REQUESTED);
        assertThat(event.getValue().getReason()).isEqualTo(reason);
        assertThat(event.getValue().getStaffUserId()).isNull();
        verifyNoMoreInteractions(audit);
    }

    private void verifySystemNotice() {
        var notice = ArgumentCaptor.forClass(io.github.ltacode.aichatbot.message.Message.class);
        verify(messages).saveAndFlush(notice.capture());
        assertThat(notice.getValue().getSenderType()).isEqualTo(SenderType.SYSTEM);
        assertThat(notice.getValue().getSequenceNo()).isEqualTo(1L);
        assertThat(notice.getValue().getContent()).contains("chuyển", "nhân viên");
    }

    @ParameterizedTest
    @CsvSource({"AGENT_ACTIVE", "CLOSED", "WAITING_AGENT"})
    void internalHandoffNeverAppendsAnotherNoticeOutsideBotActive(String status) {
        var state = mock(ConversationRepository.BotSendState.class);
        when(state.getStatus()).thenReturn(status);
        when(conversations.lockForBotReply(CONVERSATION)).thenReturn(Optional.of(state));
        when(messages.existsByIdAndConversationIdAndSenderType(CUSTOMER_MESSAGE, CONVERSATION, SenderType.CUSTOMER)).thenReturn(true);
        new InternalHandoffService(conversations, messages, audit, events).request(CONVERSATION, CUSTOMER_MESSAGE, "ML_CONNECTION_FAILURE");
        verify(conversations).lockForBotReply(CONVERSATION);
        verify(messages).existsByIdAndConversationIdAndSenderType(CUSTOMER_MESSAGE, CONVERSATION, SenderType.CUSTOMER);
        verifyNoMoreInteractions(conversations, messages);
        verifyNoInteractions(audit, events);
    }
}
