package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BotReplyPersistenceTest {
    private static final UUID CONVERSATION = UUID.fromString("00000001-1111-4111-8111-000000000001");
    private static final UUID CUSTOMER_MESSAGE = UUID.fromString("00000002-1111-4111-8111-000000000002");

    @Mock private ConversationRepository conversations;
    @Mock private MessageRepository messages;
    @Mock private ApplicationEventPublisher events;

    @ParameterizedTest
    @EnumSource(value = ConversationStatus.class, names = {"WAITING_AGENT", "AGENT_ACTIVE", "CLOSED"})
    void suppressesPreparedReplyWhenLockedConversationNoLongerAllowsBot(ConversationStatus status) {
        var snapshot = mock(ConversationRepository.BotSendState.class);
        when(snapshot.getStatus()).thenReturn(status.name());
        when(conversations.lockForBotReply(CONVERSATION)).thenReturn(Optional.of(snapshot));
        var persistence = new BotReplyPersistence(conversations, messages, events);

        var outcome = persistence.persist(CONVERSATION, CUSTOMER_MESSAGE, "RAM ghi nhận: 16 GB");

        assertThat(outcome).isEqualTo(BotReplyPersistence.Outcome.STATE_SUPPRESSED);
        verify(conversations).lockForBotReply(CONVERSATION);
        verifyNoMoreInteractions(conversations);
        verifyNoInteractions(messages, events);
    }
}
