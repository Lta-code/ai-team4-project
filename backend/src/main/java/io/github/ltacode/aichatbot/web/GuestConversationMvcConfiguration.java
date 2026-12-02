package io.github.ltacode.aichatbot.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.ConversationOwnershipService;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.handler.MappedInterceptor;

@Configuration(proxyBeanMethods = false)
@Profile("(local | test) & !migration")
public class GuestConversationMvcConfiguration {
    @Bean
    MappedInterceptor guestConversationGuard(GuestAuthenticationService authentication,
                                             ConversationOwnershipService ownership, ObjectMapper mapper,
                                             org.springframework.beans.factory.ObjectProvider<io.github.ltacode.aichatbot.customer.CustomerAuthService> customers) {
        return new MappedInterceptor(new String[] {"/api/v1/conversations/*", "/api/v1/conversations/*/**"},
                new GuestConversationInterceptor(authentication, ownership, mapper).customerIdentity(customers.getIfAvailable()));
    }
}
