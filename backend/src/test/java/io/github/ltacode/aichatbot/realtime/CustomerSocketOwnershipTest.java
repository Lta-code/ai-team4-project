package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.staff.StaffAuthentication;
import java.util.HashMap;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CustomerSocketOwnershipTest {
    @SuppressWarnings("unchecked")
    @Test void boundCustomerCookieIsCheckedAtConnectAndBeforeDelivery() {
        UUID guest=UUID.randomUUID(), chat=UUID.randomUUID();
        var auth=mock(GuestAuthenticationService.class);
        when(auth.authenticate("A".repeat(43))).thenReturn(new GuestAuthenticationService.Authentication(Optional.of(new GuestPrincipal(guest)),false));
        var subscriptions=mock(ChatSubscriptionAuthorization.class);
        String destination="/user/queue/conversations/"+chat+"/messages";
        when(subscriptions.permits(destination,guest,null)).thenReturn(true);
        BiPredicate<UUID,String> guard=mock(BiPredicate.class);
        when(guard.test(guest,"cu_test-cookie")).thenReturn(true);
        var interceptor=new ChatStompInterceptor(auth,mock(StaffAuthentication.class),subscriptions);
        interceptor.customerIdentity(guard);
        var attributes=new HashMap<String,Object>();
        attributes.put(ChatStompInterceptor.CUSTOMER_COOKIE,"cu_test-cookie");
        var connect=StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.setSessionAttributes(attributes); connect.setLeaveMutable(true);
        connect.setAcceptVersion("1.2"); connect.setHost("localhost"); connect.setNativeHeader("Authorization","Guest "+"A".repeat(43));
        interceptor.preSend(MessageBuilder.createMessage(new byte[0],connect.getMessageHeaders()),null);
        var socket=(ChatStompInterceptor.SocketIdentity)attributes.get(ChatStompInterceptor.SOCKET);
        socket.connected();
        var subscribe=StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        subscribe.setSessionAttributes(attributes); subscribe.setSubscriptionId("owned"); subscribe.setDestination(destination); subscribe.setLeaveMutable(true);
        interceptor.preSend(MessageBuilder.createMessage(new byte[0],subscribe.getMessageHeaders()),null);
        assertThat(interceptor.mayDeliver(socket,"owned",destination)).isTrue();
        when(guard.test(guest,"cu_test-cookie")).thenReturn(false);
        assertThatThrownBy(() -> interceptor.mayDeliver(socket,"owned",destination))
                .isInstanceOf(ChatStompInterceptor.RejectedFrame.class).hasMessage("FORBIDDEN");
        var another=StompHeaderAccessor.create(StompCommand.CONNECT);
        another.setSessionAttributes(new HashMap<>()); another.setLeaveMutable(true);
        another.setAcceptVersion("1.2"); another.setHost("localhost"); another.setNativeHeader("Authorization","Guest "+"A".repeat(43));
        assertThatThrownBy(() -> interceptor.preSend(MessageBuilder.createMessage(new byte[0],another.getMessageHeaders()),null))
                .isInstanceOf(ChatStompInterceptor.RejectedFrame.class).hasMessage("FORBIDDEN");
    }
}
