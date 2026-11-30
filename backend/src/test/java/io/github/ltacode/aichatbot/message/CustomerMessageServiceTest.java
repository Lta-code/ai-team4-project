package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerMessageServiceTest {
    private static final String CONTENT = "  Tiếng Việt 😀\n";
    private static final String CONTENT_HASH = "621947e598bf02969482e7fd1afd5b7175c5d2ac1f77ff9215a4361dc8a8ea77";
    private final UUID conversationId = UUID.randomUUID();
    private final GuestPrincipal principal = new GuestPrincipal(UUID.randomUUID());
    private final CustomerMessageRequest request = new CustomerMessageRequest(UUID.randomUUID(), CONTENT);

    @Mock private ConversationRepository conversations;
    @Mock private MessageRepository messages;
    @Mock private ApplicationEventPublisher events;

    @ParameterizedTest
    @EnumSource(value = ConversationStatus.class, names = {"BOT_ACTIVE", "WAITING_AGENT", "AGENT_ACTIVE"})
    void allowedStateLocksOwnedRowBeforeAllocatingAndPersistsExactCustomerPayload(ConversationStatus status) {
        var locked = mock(ConversationRepository.SendState.class);
        when(locked.getStatus()).thenReturn(status.name());
        when(locked.getLastMessageSeq()).thenReturn(0L);
        when(conversations.lockOwnedForSend(conversationId, principal.sessionId())).thenReturn(Optional.of(locked));
        when(conversations.updateOwnedMessageSequence(conversationId, principal.sessionId(), 1L)).thenReturn(1);
        UUID messageId = UUID.randomUUID();
        when(messages.save(any(Message.class))).thenAnswer(call -> {
            Message saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", messageId);
            return saved;
        });

        var response = service().send(conversationId, principal, request);
        var captured = ArgumentCaptor.forClass(Message.class);
        var order = inOrder(conversations, messages);
        order.verify(conversations).lockOwnedForSend(conversationId, principal.sessionId());
        order.verify(messages).findByConversationIdAndClientMessageId(conversationId, request.clientMessageId());
        order.verify(conversations).updateOwnedMessageSequence(conversationId, principal.sessionId(), 1L);
        order.verify(messages).save(captured.capture());
        Message persisted = captured.getValue();
        assertThat(persisted.getConversationId()).isEqualTo(conversationId);
        assertThat(persisted.getClientMessageId()).isEqualTo(request.clientMessageId());
        assertThat(persisted.getSenderType()).isEqualTo(SenderType.CUSTOMER);
        assertThat(persisted.getSenderStaffUserId()).isNull();
        assertThat(persisted.getRepliedToMessageId()).isNull();
        assertThat(persisted.getContent()).isEqualTo(CONTENT);
        assertThat(persisted.getRequestPayloadHash()).isEqualTo(CONTENT_HASH);
        assertThat(response.created()).isTrue();
        assertThat(response.message().sequenceNo()).isEqualTo("1");
        assertThat(response.toString()).doesNotContain(CONTENT);
        verify(events).publishEvent(new CustomerMessageStored(messageId, conversationId, 1L));
        if (status == ConversationStatus.BOT_ACTIVE) {
            verify(events).publishEvent(new CustomerMessageCommitted(messageId));
        }
        verifyNoMoreInteractions(events);
    }

    @Test
    void replaysExactCustomerMessageBeforeCheckingStateWithoutMutations() {
        Message stored = existingCustomer(CONTENT_HASH);
        stubExisting(stored);

        var result = service().send(conversationId, principal, request);

        assertThat(result.created()).isFalse();
        assertThat(result.message()).isEqualTo(CustomerMessageResponse.from(stored));
        var order = inOrder(conversations, messages);
        order.verify(conversations).lockOwnedForSend(conversationId, principal.sessionId());
        order.verify(messages).findByConversationIdAndClientMessageId(conversationId, request.clientMessageId());
        verifyNoMoreInteractions(conversations, messages);
        verifyNoInteractions(events);
    }

    @ParameterizedTest
    @EnumSource(value = SenderType.class, mode = EnumSource.Mode.EXCLUDE, names = "CUSTOMER")
    void rejectsAKeyFromAnotherSenderWithoutMutations(SenderType sender) {
        Message stored = existingCustomer(CONTENT_HASH);
        stored.setSenderType(sender);
        stubExisting(stored);

        assertThatThrownBy(() -> service().send(conversationId, principal, request))
                .isInstanceOf(CustomerMessageService.IdempotencyConflict.class);
        verifyOnlyLookup();
    }

    @Test
    void rejectsDifferentDecodedPayloadWithoutMutations() {
        stubExisting(existingCustomer(CONTENT_HASH));
        var changed = new CustomerMessageRequest(request.clientMessageId(), CONTENT + " ");

        assertThatThrownBy(() -> service().send(conversationId, principal, changed))
                .isInstanceOf(CustomerMessageService.IdempotencyConflict.class);
        verifyOnlyLookup();
    }

    @ParameterizedTest
    @MethodSource("invalidStoredHashes")
    void failsClosedWhenStoredHashIsMissingInvalidOrInconsistent(String hash) {
        stubExisting(existingCustomer(hash));

        assertThatThrownBy(() -> service().send(conversationId, principal, request))
                .isInstanceOf(CustomerMessageService.InvalidStoredPayload.class);
        verifyOnlyLookup();
    }

    static Stream<String> invalidStoredHashes() {
        return Stream.of(null, "invalid", "f".repeat(64));
    }

    @ParameterizedTest
    @MethodSource("hashVectors")
    void hashesOnlyDecodedContentUsingFixedUtf8Json(String json, String expected) throws Exception {
        var locked = mock(ConversationRepository.SendState.class);
        when(locked.getStatus()).thenReturn(ConversationStatus.BOT_ACTIVE.name());
        when(locked.getLastMessageSeq()).thenReturn(7L);
        when(conversations.lockOwnedForSend(conversationId, principal.sessionId())).thenReturn(Optional.of(locked));
        when(conversations.updateOwnedMessageSequence(conversationId, principal.sessionId(), 8L)).thenReturn(1);
        var captured = ArgumentCaptor.forClass(Message.class);
        when(messages.save(captured.capture())).thenAnswer(call -> call.getArgument(0));

        String decoded = new ObjectMapper().readTree(json).get("content").asText();
        service().send(conversationId, principal, new CustomerMessageRequest(UUID.randomUUID(), decoded));
        assertThat(captured.getValue().getRequestPayloadHash()).isEqualTo(expected);
    }

    static Stream<Arguments> hashVectors() {
        return Stream.of(
                Arguments.of("{\"content\":\"Hello\"}", "4463b468c94d399dd6e540df3c055c88c7c4bf423189d5e63d9c6b7c1075138e"),
                Arguments.of("{\"content\":\"\u00e9\"}", "01d325d14936d6d8dda9eb8eb6b33b2f31ff1d88ffa53b05a5331ed8d59adbfc"),
                Arguments.of(" { \"content\" : \"\\u00E9\" } ", "01d325d14936d6d8dda9eb8eb6b33b2f31ff1d88ffa53b05a5331ed8d59adbfc"),
                Arguments.of("{\"content\":\"e\\u0301\"}", "2347ecceb40204166aabc7ae5c8694b7c00c0db5f8864268c1800cd2242336e9"),
                Arguments.of("{\"content\":\" \\\"\\/\\\\\\t\\r\\u001a \"}", "061227eacbaa9a9972e220d4bfa7d10eb9b0dc3a61a039d06bf57b0fd9c1a7de"));
    }

    @Test
    void closedStateDoesNotAllocateSequenceOrInsert() {
        var locked = mock(ConversationRepository.SendState.class);
        when(locked.getStatus()).thenReturn("CLOSED");
        when(conversations.lockOwnedForSend(conversationId, principal.sessionId())).thenReturn(Optional.of(locked));
        assertThatThrownBy(() -> service().send(conversationId, principal, request))
                .isInstanceOf(CustomerMessageService.ConversationClosed.class);
        org.mockito.Mockito.verify(conversations).lockOwnedForSend(conversationId, principal.sessionId());
        verifyNoMoreInteractions(conversations);
        org.mockito.Mockito.verify(messages).findByConversationIdAndClientMessageId(conversationId, request.clientMessageId());
        verifyNoMoreInteractions(messages);
    }

    @Test
    void scopedLockMissingOutsideMvcDoesNotAllocateSequenceOrInsert() {
        when(conversations.lockOwnedForSend(conversationId, principal.sessionId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service().send(conversationId, principal, request))
                .isInstanceOf(CustomerMessageService.ConversationNotFound.class);
        org.mockito.Mockito.verify(conversations).lockOwnedForSend(conversationId, principal.sessionId());
        verifyNoMoreInteractions(conversations);
        verifyNoInteractions(messages);
    }

    private CustomerMessageService service() {
        return new CustomerMessageService(conversations, messages, new ObjectMapper(), events);
    }

    private Message existingCustomer(String hash) {
        var stored = new Message();
        stored.setConversationId(conversationId);
        stored.setClientMessageId(request.clientMessageId());
        stored.setSenderType(SenderType.CUSTOMER);
        stored.setContent(CONTENT);
        stored.setSequenceNo(9L);
        stored.setCreatedAt(Instant.EPOCH);
        stored.setRequestPayloadHash(hash);
        return stored;
    }

    private void stubExisting(Message stored) {
        var locked = mock(ConversationRepository.SendState.class);
        when(conversations.lockOwnedForSend(conversationId, principal.sessionId())).thenReturn(Optional.of(locked));
        when(messages.findByConversationIdAndClientMessageId(conversationId, request.clientMessageId())).thenReturn(Optional.of(stored));
    }

    private void verifyOnlyLookup() {
        org.mockito.Mockito.verify(conversations).lockOwnedForSend(conversationId, principal.sessionId());
        org.mockito.Mockito.verify(messages).findByConversationIdAndClientMessageId(conversationId, request.clientMessageId());
        verifyNoMoreInteractions(conversations, messages);
        verifyNoInteractions(events);
    }
}
