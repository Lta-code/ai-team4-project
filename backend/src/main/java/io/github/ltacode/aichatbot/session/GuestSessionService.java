package io.github.ltacode.aichatbot.session;

import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
public class GuestSessionService {
    private final GuestTokenService tokens;
    private final CustomerSessionRepository sessions;
    private final ConversationRepository conversations;

    public GuestSessionService(GuestTokenService tokens, CustomerSessionRepository sessions,
                               ConversationRepository conversations) {
        this.tokens = tokens;
        this.sessions = sessions;
        this.conversations = conversations;
    }

    @Transactional
    public GuestSessionResponse create() {
        return create(null);
    }

    @Transactional
    public GuestSessionResponse create(io.github.ltacode.aichatbot.customer.CustomerAuthService.Login login) {
        var issued = tokens.issue();
        CustomerSession session = new CustomerSession();
        session.setPublicTokenHash(issued.tokenHash());
        session.setCreatedAt(issued.createdAt());
        session.setExpiresAt(issued.expiresAt());
        if (login!=null) {
            session.setCustomerId(login.account().id());
            session.setAccountSessionId(login.sessionId());
        }
        // The conversation holds a scalar FK, so flush its parent first in this transaction.
        UUID sessionId = sessions.saveAndFlush(session).getId();

        Conversation conversation = new Conversation();
        conversation.setCustomerSessionId(sessionId);
        conversation.setStatus(ConversationStatus.BOT_ACTIVE);
        conversation.setLastMessageSeq(0L);
        conversation.setCreatedAt(issued.createdAt());
        conversation.setUpdatedAt(issued.createdAt());
        Conversation saved = conversations.save(conversation);

        return new GuestSessionResponse(issued.rawToken(), saved.getId(), saved.getStatus(),
                issued.createdAt(), issued.expiresAt());
    }
}
