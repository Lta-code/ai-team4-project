package io.github.ltacode.aichatbot.realtime;

import java.io.IOException;
import java.nio.ByteBuffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompDecoder;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;
import org.springframework.web.socket.handler.WebSocketSessionDecorator;

final class ChatMessageDeliveryGuard implements WebSocketHandlerDecoratorFactory {
    private static final Logger LOG = LoggerFactory.getLogger(ChatMessageDeliveryGuard.class);
    private final ChatStompInterceptor authorization;
    private final TransactionTemplate freshRead;
    private final StompDecoder decoder = new StompDecoder();

    ChatMessageDeliveryGuard(ChatStompInterceptor authorization, PlatformTransactionManager transactions) {
        this.authorization = authorization;
        this.freshRead = new TransactionTemplate(transactions);
        freshRead.setReadOnly(true);
        freshRead.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        freshRead.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        freshRead.setTimeout(3);
    }

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                // Spring adds its concurrent send buffer around this delegate.
                super.afterConnectionEstablished(new WebSocketSessionDecorator(session) {
                    @Override
                    public void sendMessage(WebSocketMessage<?> message) throws IOException {
                        if (maySend(session, message)) {
                            super.sendMessage(message);
                        }
                    }
                });
            }
        };
    }

    private boolean maySend(WebSocketSession session, WebSocketMessage<?> message) {
        if (message instanceof PingMessage || message instanceof PongMessage) {
            return true;
        }
        ByteBuffer bytes;
        if (message instanceof TextMessage text) {
            bytes = ByteBuffer.wrap(text.asBytes());
        } else if (message instanceof BinaryMessage binary) {
            bytes = binary.getPayload().asReadOnlyBuffer();
        } else {
            return false;
        }
        try {
            var frames = decoder.decode(bytes);
            if (bytes.hasRemaining() || frames.size() != 1) {
                return false;
            }
            var frame = MessageHeaderAccessor.getAccessor(frames.getFirst(), StompHeaderAccessor.class);
            if (frame == null) {
                return false;
            }
            if (frame.isHeartbeat() || frame.getCommand() == StompCommand.CONNECTED
                    || frame.getCommand() == StompCommand.ERROR || frame.getCommand() == StompCommand.RECEIPT) {
                return true;
            }
            if (frame.getCommand() != StompCommand.MESSAGE || !session.isOpen()
                    || !(session.getAttributes().get(ChatStompInterceptor.SOCKET) instanceof ChatStompInterceptor.SocketIdentity socket)) {
                return false;
            }
            String subscription = frame.getSubscriptionId();
            String destination = frame.getDestination();
            return Boolean.TRUE.equals(freshRead.execute(status -> authorization.mayDeliver(socket, subscription, destination)))
                    && session.isOpen() && session.getAttributes().get(ChatStompInterceptor.SOCKET) == socket
                    && socket.hasSubscription(subscription, destination);
        } catch (ChatStompInterceptor.RejectedFrame denied) {
            return false;
        } catch (RuntimeException failure) {
            LOG.warn("WebSocket frame dropped because current delivery authorization could not be verified");
            return false;
        }
    }
}
