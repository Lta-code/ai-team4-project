package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.message.BotMessageCommitted;
import io.github.ltacode.aichatbot.message.CustomerMessageStored;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.message.StaffMessageCommitted;
import io.github.ltacode.aichatbot.handoff.StaffQueueChanged;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@Profile("(local | test) & !migration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class MessageCreatedPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(MessageCreatedPublisher.class);
    private final SimpMessagingTemplate broker;
    private final SimpUserRegistry users;

    MessageCreatedPublisher(SimpMessagingTemplate broker, SimpUserRegistry users) {
        this.broker = broker;
        this.users = users;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void customer(CustomerMessageStored event) {
        publish(event.conversationId(), event.messageId(), event.sequenceNo(), SenderType.CUSTOMER);
    }

    @EventListener
    void bot(BotMessageCommitted event) {
        publish(event.conversationId(), event.messageId(), event.sequenceNo(), SenderType.BOT);
    }

    @EventListener
    void staff(StaffMessageCommitted event) {
        publish(event.conversationId(), event.messageId(), event.sequenceNo(), SenderType.STAFF);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void queue(StaffQueueChanged event) {
        String destination = "/queue/staff-events";
        try {
            var recipients = users.findSubscriptions(subscription -> ("/user" + destination).equals(subscription.getDestination()))
                    .stream().map(subscription -> subscription.getSession().getUser().getName()).distinct().toList();
            var notification = new QueueNotification("CONVERSATION_UPDATED", event.conversationId(), event.status());
            for (String recipient : recipients) {
                try {
                    broker.convertAndSendToUser(recipient, destination, notification);
                } catch (RuntimeException failure) {
                    LOG.warn("Queue notification publication failed conversationId={}", event.conversationId());
                }
            }
        } catch (RuntimeException failure) {
            LOG.warn("Queue notification recipients unavailable conversationId={}", event.conversationId());
        }
    }

    private void publish(UUID conversationId, UUID messageId, long sequenceNo, SenderType senderType) {
        String destination = "/queue/conversations/" + conversationId + "/messages";
        String logicalDestination = "/user" + destination;
        var payload = new Notification("MESSAGE_CREATED", conversationId, messageId, Long.toString(sequenceNo), senderType);
        List<String> recipients;
        try {
            recipients = users.findSubscriptions(subscription -> logicalDestination.equals(subscription.getDestination())).stream()
                    .map(subscription -> subscription.getSession().getUser().getName()).distinct().toList();
        } catch (RuntimeException failure) {
            LOG.warn("Message notification recipients unavailable messageId={}", messageId);
            return;
        }
        for (String recipient : recipients) {
            try {
                broker.convertAndSendToUser(recipient, destination, payload);
            } catch (RuntimeException failure) {
                LOG.warn("Message notification publication failed messageId={}", messageId);
            }
        }
    }

    private record Notification(String type, UUID conversationId, UUID messageId, String sequenceNo, SenderType senderType) { }
    private record QueueNotification(String type, UUID conversationId, ConversationStatus status) { }
}
