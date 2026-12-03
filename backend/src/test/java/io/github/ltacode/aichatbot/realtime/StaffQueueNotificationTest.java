package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.handoff.StaffQueueChanged;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.event.EventListenerMethodProcessor;
import org.springframework.context.event.DefaultEventListenerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpSubscription;
import org.springframework.messaging.simp.user.SimpSubscriptionMatcher;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StaffQueueNotificationTest {
    @Test
    void emitsInvalidationOnlyAfterCommitToAuthorizedSubscriptionsNeverOnRollbackOrWithoutTransaction() {
        var broker = mock(SimpMessagingTemplate.class);
        var users = mock(SimpUserRegistry.class);
        var subscriptions = Set.of(subscription("staff-1", "/user/queue/staff-events"),
                subscription("staff-1", "/user/queue/staff-events"),
                subscription("admin-1", "/user/queue/staff-events"),
                subscription("guest-1", "/user/queue/conversations/other/messages"));
        when(users.findSubscriptions(any())).thenAnswer(call -> {
            SimpSubscriptionMatcher matcher = call.getArgument(0);
            return subscriptions.stream().filter(matcher::match).collect(Collectors.toSet());
        });
        try (var context = new GenericApplicationContext()) {
            context.registerBean(EventListenerMethodProcessor.class);
            context.registerBean(DefaultEventListenerFactory.class);
            context.registerBean(TransactionalEventListenerFactory.class);
            context.registerBean(MessageCreatedPublisher.class, () -> new MessageCreatedPublisher(broker, users));
            context.refresh();
            var tx = new TransactionTemplate(new TestTransactions());
            var event = new StaffQueueChanged(UUID.randomUUID(), ConversationStatus.WAITING_AGENT);
            tx.executeWithoutResult(status -> {
                context.publishEvent(event);
                verifyNoInteractions(broker);
            });
            verify(broker).convertAndSendToUser(eq("staff-1"), eq("/queue/staff-events"), any(Object.class));
            verify(broker).convertAndSendToUser(eq("admin-1"), eq("/queue/staff-events"), any(Object.class));
            verifyNoMoreInteractions(broker);
            clearInvocations(broker, users);
            tx.executeWithoutResult(status -> {
                context.publishEvent(new StaffQueueChanged(event.conversationId(), ConversationStatus.AGENT_ACTIVE));
                status.setRollbackOnly();
            });
            context.publishEvent(event);
            verifyNoInteractions(broker, users);
        }
    }

    private static SimpSubscription subscription(String name, String destination) {
        var subscription = mock(SimpSubscription.class);
        var session = mock(SimpSession.class);
        var user = mock(SimpUser.class);
        when(subscription.getDestination()).thenReturn(destination);
        lenient().when(subscription.getSession()).thenReturn(session);
        lenient().when(session.getUser()).thenReturn(user);
        lenient().when(user.getName()).thenReturn(name);
        return subscription;
    }

    /** Real Spring synchronization/commit dispatch; no database is needed for this event boundary test. */
    private static class TestTransactions extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }
    }
}
