package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.staff.*;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MessageHistoryServiceTest {
    private final UUID id = UUID.randomUUID();
    private final UUID staffId = UUID.randomUUID();
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final MessageRepository messages = mock(MessageRepository.class);
    private final MessageHistoryService history = new MessageHistoryService(conversations, messages, new StaffConversationAccess(conversations));
    private final StaffPrincipal principal = new StaffPrincipal(staffId, "staff@example.test", StaffRole.STAFF);

    @Test
    void assignedStaffReadsBoundedPageAndStringCursor() {
        when(conversations.existsByIdAndAssignedStaffIdAndStatus(id, staffId, ConversationStatus.AGENT_ACTIVE)).thenReturn(true);
        var first = new Message(); first.setSequenceNo(2L); first.setContent("Customer message");
        var next = new Message(); next.setSequenceNo(3L);
        when(messages.findAssignedHistoryPage(id, staffId, 1, 2)).thenReturn(List.of(first, next));
        var page = history.readStaff(id, principal, 1, 1);
        assertThat(page.messages()).hasSize(1);
        assertThat(page.nextSeq()).isEqualTo("2");
        assertThat(page.hasMore()).isTrue();
        assertThat(page.status()).isEqualTo("AGENT_ACTIVE");
    }

    @Test
    void otherStaffOrInactiveConversationCannotReadMessages() {
        assertThatThrownBy(() -> history.readStaff(id, principal, 0, 50))
                .isInstanceOf(MessageHistoryService.StaffHistoryForbidden.class);
        verifyNoInteractions(messages);
    }

    @Test
    void adminAndMissingPrincipalCannotReadStaffHistory() {
        assertThatThrownBy(() -> history.readStaff(id, new StaffPrincipal(staffId, "admin@example.test", StaffRole.ADMIN), 0, 50))
                .isInstanceOf(MessageHistoryService.StaffHistoryForbidden.class);
        assertThatThrownBy(() -> history.readStaff(id, null, 0, 50))
                .isInstanceOf(MessageHistoryService.StaffHistoryForbidden.class);
        verifyNoInteractions(messages, conversations);
    }

    @Test
    void guestReceivesCurrentStatusEvenWhenNoNewMessagesExist() {
        var guest = new GuestPrincipal(UUID.randomUUID());
        when(conversations.findOwnedStatus(id, guest.sessionId())).thenReturn(Optional.of("AGENT_ACTIVE"));
        when(messages.findOwnedHistoryPage(id, guest.sessionId(), 9, 51)).thenReturn(List.of());
        var page = history.read(id, guest, 9, 50);
        assertThat(page.status()).isEqualTo("AGENT_ACTIVE");
        assertThat(page.nextSeq()).isEqualTo("9");
    }

    @Test
    void otherGuestCannotReadMessagesOrState() {
        var guest = new GuestPrincipal(UUID.randomUUID());
        assertThatThrownBy(() -> history.read(id, guest, 0, 50)).isInstanceOf(MessageHistoryService.ConversationNotFound.class);
        verifyNoInteractions(messages);
    }

    @Test
    void paginationValidationPrecedesHistoryReads() {
        assertThatThrownBy(() -> history.readStaff(id, principal, -1, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> history.readStaff(id, principal, 0, 101)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(conversations, messages);
    }
}
