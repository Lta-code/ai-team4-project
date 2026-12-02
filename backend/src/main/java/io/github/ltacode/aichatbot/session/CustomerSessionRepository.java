package io.github.ltacode.aichatbot.session;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerSessionRepository extends JpaRepository<CustomerSession, UUID> {
    Optional<CustomerSession> findByPublicTokenHash(String publicTokenHash);

    @org.springframework.data.jpa.repository.Query(value="""
            SELECT EXISTS(SELECT 1 FROM public.customer_login_sessions s JOIN public.customers c ON c.id=s.customer_id
                WHERE s.id=:login AND s.customer_id=:customer AND s.revoked_at IS NULL
                  AND s.expires_at>CURRENT_TIMESTAMP AND c.is_active)
            """,nativeQuery=true)
    boolean accountSessionActive(@org.springframework.data.repository.query.Param("login") UUID login,
                                 @org.springframework.data.repository.query.Param("customer") UUID customer);
}
