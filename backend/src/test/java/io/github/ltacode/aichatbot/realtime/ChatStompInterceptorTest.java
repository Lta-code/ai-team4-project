package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.staff.StaffRole;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ChatStompInterceptorTest {
    private static final UUID CHAT = UUID.fromString("87922892-26bb-44b0-9e92-39fabc4e3d23");
    private static final UUID ACTOR = UUID.randomUUID();
    private static final String STREAM = "/user/queue/conversations/" + CHAT + "/messages";
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final ChatSubscriptionAuthorization authorization = new ChatSubscriptionAuthorization(conversations);

    @ParameterizedTest
    @ValueSource(strings = {
        "/user/queue/conversations/*/messages", "/user/queue/conversations/**", "/queue/staff-events",
        "/topic/chat", "/user/other/queue/staff-events", "/app/chat", "/user/queue/staff-events?topic=x",
        "/user/queue/conversations/87922892-26bb-44b0-9e92-39fabc4e3d23%2Fmessages",
        "/user/queue/conversations/87922892-26BB-44B0-9E92-39FABC4E3D23/messages",
        "/user/queue/conversations/87922892-26bb-44b0-9e92-39fabc4e3d23/messages/"
    })
    void deniesAlternativeDestinationsWithoutQueryingPostgres(String destination) {
        assertThat(authorization.permits(destination, ACTOR, null)).isFalse();
        assertThat(authorization.permits(destination, ACTOR, StaffRole.STAFF)).isFalse();
        verifyNoInteractions(conversations);
    }

    @Test
    void queueScopeIsSeparateFromConversationScope() {
        String queue = "/user/queue/staff-events";
        assertThat(authorization.permits(queue, ACTOR, null)).isFalse();
        assertThat(authorization.permits(queue, ACTOR, StaffRole.STAFF)).isTrue();
        assertThat(authorization.permits(queue, ACTOR, StaffRole.ADMIN)).isTrue();
        assertThat(authorization.permits(STREAM, ACTOR, StaffRole.ADMIN)).isFalse();
        verifyNoInteractions(conversations);
    }

    @Test
    void bindsOnlyTheServerIdentityToTheCurrentScopedQuery() {
        when(conversations.existsByIdAndCustomerSessionId(CHAT, ACTOR)).thenReturn(true);
        when(conversations.existsByIdAndAssignedStaffIdAndStatus(CHAT, ACTOR, ConversationStatus.AGENT_ACTIVE)).thenReturn(true);
        assertThat(authorization.permits(STREAM, ACTOR, null)).isTrue();
        assertThat(authorization.permits(STREAM, ACTOR, StaffRole.STAFF)).isTrue();
        assertThat(authorization.permits(STREAM, UUID.randomUUID(), null)).isFalse();
        assertThat(authorization.permits(STREAM, UUID.randomUUID(), StaffRole.STAFF)).isFalse();
    }
}
