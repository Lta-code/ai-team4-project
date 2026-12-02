package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.staff.StaffAuthentication;
import io.github.ltacode.aichatbot.staff.StaffRole;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;

final class ChatStompInterceptor implements ChannelInterceptor {
    static final String SOCKET = ChatStompInterceptor.class.getName() + ".socket";
    private static final int MAX_SUBSCRIPTIONS = 8;
    private static final Pattern CREDENTIAL = Pattern.compile("(?i:(Guest|Bearer)) +([A-Za-z0-9_-]{43,46})");
    private static final Pattern SUBSCRIPTION_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Set<String> CONNECT_HEADERS = Set.of("accept-version", "host", "heart-beat", "content-length");
    private static final Set<String> SUBSCRIBE_HEADERS = Set.of("id", "destination", "ack", "content-length");
    private static final Set<String> UNSUBSCRIBE_HEADERS = Set.of("id", "content-length");

    private final GuestAuthenticationService guests;
    private final StaffAuthentication staff;
    private final ChatSubscriptionAuthorization subscriptions;
    static final String CUSTOMER_COOKIE = ChatStompInterceptor.class.getName()+".customerCookie";
    private java.util.function.BiPredicate<UUID,String> customerIdentity = (id,cookie) -> true;

    void customerIdentity(java.util.function.BiPredicate<UUID,String> guard) { customerIdentity=guard; }

    ChatStompInterceptor(GuestAuthenticationService guests, StaffAuthentication staff,
                         ChatSubscriptionAuthorization subscriptions) {
        this.guests = guests;
        this.staff = staff;
        this.subscriptions = subscriptions;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (frame == null || frame.getSessionAttributes() == null) {
            throw rejected("FORBIDDEN");
        }
        var attributes = frame.getSessionAttributes();
        var socket = (SocketIdentity) attributes.get(SOCKET);
        if (frame.isHeartbeat()) {
            requireConnected(socket);
            return message;
        }
        if (frame.getCommand() == null) {
            throw rejected("FORBIDDEN");
        }
        switch (frame.getCommand()) {
            case CONNECT, STOMP -> {
                String authorization = removeAuthorization(frame);
                if (socket != null) {
                    throw rejected("FORBIDDEN");
                }
                requireHeaders(frame, message, CONNECT_HEADERS);
                if (!frame.getAcceptVersion().contains("1.2") || frame.getHost() == null || frame.getHost().isBlank()) {
                    throw rejected("VALIDATION_ERROR");
                }
                var match = CREDENTIAL.matcher(authorization);
                if (!match.matches()) {
                    throw rejected("UNAUTHENTICATED");
                }
                String token = match.group(2);
                boolean guest = match.group(1).equalsIgnoreCase("Guest");
                String customerCookie=(String)attributes.get(CUSTOMER_COOKIE);
                var identity = verify(token, guest,customerCookie);
                var connection = new SocketIdentity(token, guest, identity,customerCookie);
                attributes.put(SOCKET, connection);
                frame.setUser(connection);
            }
            case SUBSCRIBE -> {
                requireConnected(socket);
                requireHeaders(frame, message, SUBSCRIBE_HEADERS);
                String id = subscriptionId(frame);
                if (frame.getAck() != null && !"auto".equals(frame.getAck())) {
                    throw rejected("FORBIDDEN");
                }
                var current = verify(socket.token, socket.guest,socket.customerCookie);
                if (!socket.identity.equals(current)) {
                    throw rejected("UNAUTHENTICATED");
                }
                if (!subscriptions.permits(frame.getDestination(), current.id(), current.staffRole())) {
                    throw rejected("FORBIDDEN");
                }
                if (socket.destinations.size() >= MAX_SUBSCRIPTIONS) {
                    throw rejected("RATE_LIMITED");
                }
                if (socket.destinations.putIfAbsent(id, frame.getDestination()) != null) {
                    throw rejected("FORBIDDEN");
                }
            }
            case UNSUBSCRIBE -> {
                requireConnected(socket);
                requireHeaders(frame, message, UNSUBSCRIBE_HEADERS);
                if (socket.destinations.remove(subscriptionId(frame)) == null) {
                    throw rejected("FORBIDDEN");
                }
            }
            case DISCONNECT -> attributes.remove(SOCKET);
            default -> throw rejected("FORBIDDEN");
        }
        return message;
    }

    boolean mayDeliver(SocketIdentity socket, String subscriptionId, String destination) {
        if (socket == null || !socket.hasSubscription(subscriptionId, destination)) {
            return false;
        }
        var current = verify(socket.token, socket.guest,socket.customerCookie);
        return socket.identity.equals(current) && subscriptions.permits(destination, current.id(), current.staffRole());
    }

    private Identity verify(String token, boolean guest,String customerCookie) {
        if (guest) {
            var result = guests.authenticate(token);
            if (result.expired()) {
                throw rejected("SESSION_EXPIRED");
            }
            var principal=result.principal().orElseThrow(() -> rejected("UNAUTHENTICATED"));
            if (!customerIdentity.test(principal.sessionId(),customerCookie)) throw rejected("FORBIDDEN");
            return new Identity(principal.sessionId(), null);
        }
        var principal = staff.resolve(token);
        if (principal == null) {
            throw rejected("UNAUTHENTICATED");
        }
        return new Identity(principal.staffId(), principal.role());
    }

    private static void requireConnected(SocketIdentity socket) {
        if (socket == null || !socket.connected) {
            throw rejected("UNAUTHENTICATED");
        }
    }

    private static String removeAuthorization(StompHeaderAccessor frame) {
        var names = frame.toNativeHeaderMap().keySet().stream().filter("Authorization"::equalsIgnoreCase).toList();
        List<String> values = names.size() == 1 ? frame.getNativeHeader(names.getFirst()) : List.of();
        String authorization = values != null && values.size() == 1 ? values.getFirst() : "";
        names.forEach(frame::removeNativeHeader);
        if (authorization.length() > 80) {
            throw rejected("UNAUTHENTICATED");
        }
        return authorization;
    }

    private static void requireHeaders(StompHeaderAccessor frame, Message<?> message, Set<String> allowed) {
        if (((byte[]) message.getPayload()).length != 0 || frame.toNativeHeaderMap().entrySet().stream()
                .anyMatch(header -> !allowed.contains(header.getKey()) || header.getValue().size() != 1)) {
            throw rejected("FORBIDDEN");
        }
    }

    private static String subscriptionId(StompHeaderAccessor frame) {
        String id = frame.getSubscriptionId();
        if (id == null || !SUBSCRIPTION_ID.matcher(id).matches()) {
            throw rejected("FORBIDDEN");
        }
        return id;
    }

    private static RejectedFrame rejected(String code) {
        return new RejectedFrame(code);
    }

    private record Identity(UUID id, StaffRole staffRole) { }

    static final class SocketIdentity implements Principal {
        private final String name = "ws:" + UUID.randomUUID();
        private final String token;
        private final boolean guest;
        private final Identity identity;
        private final String customerCookie;
        private final Map<String, String> destinations = new ConcurrentHashMap<>();
        private volatile boolean connected;

        private SocketIdentity(String token, boolean guest, Identity identity,String customerCookie) {
            this.token = token;
            this.guest = guest;
            this.identity = identity;
            this.customerCookie = customerCookie;
        }

        void connected() {
            connected = true;
        }

        boolean hasSubscription(String id, String destination) {
            return connected && id != null && destination != null && destination.equals(destinations.get(id));
        }

        @Override public String getName() { return name; }
        @Override public String toString() { return name; }
    }

    static final class RejectedFrame extends RuntimeException {
        RejectedFrame(String code) {
            super(code);
        }
    }
}
