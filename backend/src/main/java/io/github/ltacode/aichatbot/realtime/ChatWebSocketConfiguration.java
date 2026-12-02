package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.staff.StaffAuthentication;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
@Profile("(local | test) & !migration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class ChatWebSocketConfiguration implements WebSocketMessageBrokerConfigurer {
    private final ChatStompInterceptor inbound;
    private final ChatMessageDeliveryGuard delivery;
    private final TaskScheduler scheduler;
    private final List<String> origins;

    @org.springframework.beans.factory.annotation.Autowired
    ChatWebSocketConfiguration(GuestAuthenticationService guests, StaffAuthentication staff, ConversationRepository conversations,
                               PlatformTransactionManager transactions,
                               @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler,
                               @Value("${chatbot.websocket.allowed-origins}") String configuredOrigins,
                               io.github.ltacode.aichatbot.customer.CustomerAuthService customers) {
        this(guests,staff,conversations,transactions,scheduler,configuredOrigins);
        inbound.customerIdentity(customers::mayUseGuest);
    }

    ChatWebSocketConfiguration(GuestAuthenticationService guests, StaffAuthentication staff, ConversationRepository conversations,
                               PlatformTransactionManager transactions,
                               @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler,
                               @Value("${chatbot.websocket.allowed-origins}") String configuredOrigins) {
        this.inbound = new ChatStompInterceptor(guests, staff, new ChatSubscriptionAuthorization(conversations));
        this.delivery = new ChatMessageDeliveryGuard(inbound, transactions);
        this.scheduler = scheduler;
        this.origins = Arrays.stream(configuredOrigins.split(",", -1)).map(String::strip).map(ChatWebSocketConfiguration::origin)
                .distinct().toList();
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.setErrorHandler(new SafeErrors());
        registry.addEndpoint("/ws/chat").setAllowedOrigins(origins.toArray(String[]::new))
                .addInterceptors(new ExactOrigin(origins));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setUserDestinationPrefix("/user");
        registry.enableSimpleBroker("/queue").setTaskScheduler(scheduler).setHeartbeatValue(new long[]{10_000, 10_000});
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        // Finish broker registration in the same call as authorization and keep ERROR handling in Spring's socket handler.
        registration.executor(new SyncTaskExecutor()).interceptors(inbound);
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.taskExecutor().corePoolSize(2).maxPoolSize(2).queueCapacity(64);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registry) {
        registry.setMessageSizeLimit(64 * 1024).setSendBufferSizeLimit(1024 * 1024)
                .setTimeToFirstMessage(10_000).setSendTimeLimit(10_000).addDecoratorFactory(delivery);
    }

    @EventListener
    void connected(SessionConnectedEvent event) {
        if (event.getUser() instanceof ChatStompInterceptor.SocketIdentity socket) {
            socket.connected();
        }
    }

    private static String origin(String value) {
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("Invalid CHAT_WS_ALLOWED_ORIGINS entry");
        }
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawUserInfo() != null || !uri.getRawPath().isEmpty() || uri.getRawQuery() != null
                || uri.getRawFragment() != null || uri.getPort() == 0 || uri.getPort() > 65535 || value.endsWith(":")) {
            throw new IllegalArgumentException("CHAT_WS_ALLOWED_ORIGINS requires an exact HTTP(S) origin");
        }
        return value;
    }

    private record ExactOrigin(List<String> allowed) implements HandshakeInterceptor {
        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                       Map<String, Object> attributes) {
            var values = request.getHeaders().getOrEmpty(HttpHeaders.ORIGIN);
            if (values.size() != 1 || !allowed.contains(values.getFirst())) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            if (request.getURI().getRawQuery() != null) {
                response.setStatusCode(HttpStatus.BAD_REQUEST);
                return false;
            }
            var protocols = request.getHeaders().getValuesAsList("Sec-WebSocket-Protocol");
            if (protocols.isEmpty() || !"v12.stomp".equals(protocols.getFirst())) {
                response.setStatusCode(HttpStatus.BAD_REQUEST);
                return false;
            }
            String cookie=io.github.ltacode.aichatbot.customer.CustomerAuthController.cookieHeader(request.getHeaders().getFirst(HttpHeaders.COOKIE));
            if (cookie!=null) attributes.put(ChatStompInterceptor.CUSTOMER_COOKIE,cookie);
            return true;
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler, Exception error) { }
    }

    private static final class SafeErrors extends StompSubProtocolErrorHandler {
        @Override
        public Message<byte[]> handleClientMessageProcessingError(Message<byte[]> message, Throwable failure) {
            String code = message == null ? "VALIDATION_ERROR" : "INTERNAL_ERROR";
            if (message != null) {
                var attributes = SimpMessageHeaderAccessor.getSessionAttributes(message.getHeaders());
                if (attributes != null) {
                    // A second frame delivered with a rejected frame must not reuse its binding.
                    attributes.remove(ChatStompInterceptor.SOCKET);
                }
                if (SimpMessageHeaderAccessor.getSessionId(message.getHeaders()) == null) {
                    code = "UNAUTHENTICATED";
                }
            }
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof ChatStompInterceptor.RejectedFrame rejected) {
                    code = rejected.getMessage();
                    break;
                }
            }
            var headers = StompHeaderAccessor.create(StompCommand.ERROR);
            headers.setMessage(code);
            headers.setContentType(MediaType.APPLICATION_JSON);
            String payload = """
                    {"code":"%s","message":"STOMP request rejected","requestId":"%s","details":{}}
                    """.formatted(code, UUID.randomUUID());
            return MessageBuilder.createMessage(payload.getBytes(StandardCharsets.UTF_8), headers.getMessageHeaders());
        }
    }
}
