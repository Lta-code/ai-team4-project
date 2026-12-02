package io.github.ltacode.aichatbot.customer;

import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
@Profile("(local | test) & !migration")
public class CustomerIdentityQuery {
    private final JdbcClient db;
    public CustomerIdentityQuery(JdbcClient db) { this.db=db; }
    /** Caller must already have authorized access to this conversation. */
    public CustomerIdentity forConversation(UUID id) {
        return db.sql("""
                SELECT a.id,a.full_name,a.username FROM public.conversations c
                JOIN public.customer_sessions s ON s.id=c.customer_session_id
                JOIN public.customers a ON a.id=s.customer_id WHERE c.id=:id
                """).param("id",id).query((r,i)->new CustomerIdentity(r.getObject("id",UUID.class),r.getString("full_name"),r.getString("username")))
                .optional().orElse(null);
    }
}
