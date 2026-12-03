package io.github.ltacode.aichatbot.customer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("(local | test) & !migration")
public class CustomerAuthService {
    private final JdbcClient db;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummy = passwords.encode(UUID.randomUUID().toString());
    private final SecureRandom random = new SecureRandom();
    static final long TTL_SECONDS = 7200;

    public CustomerAuthService(JdbcClient db) { this.db = db; }

    @Transactional
    public Account register(String fullName, String username, String email, String password, String confirm) {
        username = canonical(username); email = canonical(email);
        if (fullName == null || fullName.strip().isEmpty() || fullName.length() > 120
                || fullName.codePoints().anyMatch(Character::isISOControl)) throw new Invalid("fullName", "Bạn nhập họ và tên, tối đa 120 ký tự nhé.");
        if (username == null || !username.matches("[a-z0-9][a-z0-9_.-]{2,29}")) throw new Invalid("username", "Tên tài khoản gồm 3–30 ký tự: chữ, số, dấu chấm, gạch dưới hoặc gạch ngang.");
        if (email == null || email.length() > 255 || !email.matches("[a-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+")) throw new Invalid("email", "Bạn nhập địa chỉ email hợp lệ nhé.");
        if (!validPassword(password)) throw new Invalid("password", "Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8.");
        if (!password.equals(confirm)) throw new Invalid("confirmPassword", "Mật khẩu xác nhận chưa khớp.");
        if (internalEmailExists(email)) throw new DuplicateAccount();
        try {
            return db.sql("""
                    INSERT INTO public.customers(full_name,username,email,password_hash)
                    VALUES (:name,:username,:email,:hash)
                    RETURNING id,full_name,username,email,is_active,created_at,updated_at
                    """).params(Map.of("name", fullName.strip(), "username", username, "email", email, "hash", passwords.encode(password)))
                    .query((r,i) -> account(r)).single();
        } catch (DuplicateKeyException conflict) { throw new DuplicateAccount(); }
    }

    private boolean internalEmailExists(String email) {
        return db.sql("SELECT EXISTS(SELECT 1 FROM public.staff_users WHERE lower(email) = :email)")
                .param("email", email).query(Boolean.class).single();
    }

    IdentifierKind identifierKind(String identifier) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM public.customers WHERE username = :identifier OR email = :identifier) AS customer,
                       EXISTS(SELECT 1 FROM public.staff_users WHERE lower(email) = :identifier) AS internal
                """).param("identifier", identifier).query((row, index) -> {
            boolean customer = row.getBoolean("customer");
            boolean internal = row.getBoolean("internal");
            if (customer && internal) return IdentifierKind.COLLISION;
            return internal ? IdentifierKind.INTERNAL : IdentifierKind.CUSTOMER_OR_UNKNOWN;
        }).single();
    }

    enum IdentifierKind { CUSTOMER_OR_UNKNOWN, INTERNAL, COLLISION }

    @Transactional
    public Issued login(String identifier, String password, String previousToken) {
        identifier = canonical(identifier);
        if (identifier == null || identifier.isBlank() || identifier.length() > 255 || !validPassword(password)) throw new BadCredentials();
        var row = db.sql("""
                SELECT id,full_name,username,email,is_active,created_at,updated_at,password_hash
                FROM public.customers WHERE username=:identifier OR email=:identifier
                """).param("identifier", identifier)
                .query((r,i) -> new LoginRow(account(r), r.getString("password_hash"))).optional().orElse(null);
        boolean matched = passwords.matches(password, row == null ? dummy : row.hash());
        if (row == null || !matched || !row.account().active()) throw new BadCredentials();
        revoke(previousToken);
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        String token = "cu_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expires = Instant.now().plusSeconds(TTL_SECONDS);
        UUID id = db.sql("""
                INSERT INTO public.customer_login_sessions(customer_id,token_hash,expires_at)
                VALUES (:customer,:hash,:expires) RETURNING id
                """).params(Map.of("customer", row.account().id(), "hash", digest(token), "expires", OffsetDateTime.ofInstant(expires, java.time.ZoneOffset.UTC)))
                .query(UUID.class).single();
        return new Issued(token, new Login(id, row.account(), expires));
    }

    public Login resolve(String token) {
        if (token == null || !token.matches("cu_[A-Za-z0-9_-]{43}")) return null;
        return db.sql("""
                SELECT c.id,c.full_name,c.username,c.email,c.is_active,c.created_at,c.updated_at,
                       s.id AS login_id,s.expires_at
                FROM public.customer_login_sessions s JOIN public.customers c ON c.id=s.customer_id
                WHERE s.token_hash=:hash AND s.revoked_at IS NULL AND s.expires_at>CURRENT_TIMESTAMP AND c.is_active
                """).param("hash", digest(token)).query((r,i) -> new Login(r.getObject("login_id", UUID.class), account(r),
                        r.getObject("expires_at",OffsetDateTime.class).toInstant())).optional().orElse(null);
    }

    @Transactional
    public void revoke(String token) {
        if (token != null && token.matches("cu_[A-Za-z0-9_-]{43}")) {
            db.sql("UPDATE public.customer_login_sessions SET revoked_at=CURRENT_TIMESTAMP WHERE token_hash=:hash AND revoked_at IS NULL")
                    .param("hash", digest(token)).update();
        }
    }

    @Transactional
    public void attach(Login login, String guestToken) {
        if (guestToken == null || !guestToken.matches("[A-Za-z0-9_-]{43}")) throw new GuestNotOwned();
        var guest = db.sql("SELECT id,customer_id FROM public.customer_sessions WHERE public_token_hash=:hash AND expires_at>CURRENT_TIMESTAMP FOR NO KEY UPDATE")
                .param("hash", digest(guestToken)).query((r,i) -> new Guest(r.getObject("id",UUID.class),r.getObject("customer_id",UUID.class)))
                .optional().orElseThrow(GuestNotOwned::new);
        if (guest.customerId() != null && !guest.customerId().equals(login.account().id())) throw new GuestNotOwned();
        // Check the authenticated login again inside this write transaction; a revoked cookie cannot attach.
        if (!db.sql("SELECT EXISTS(SELECT 1 FROM public.customer_login_sessions WHERE id=:id AND customer_id=:customer AND revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP)")
                .params(Map.of("id", login.sessionId(), "customer", login.account().id())).query(Boolean.class).single()) throw new BadCredentials();
        db.sql("UPDATE public.customer_sessions SET customer_id=:customer,account_session_id=:login WHERE id=:id")
                .params(Map.of("customer", login.account().id(), "login", login.sessionId(), "id", guest.id())).update();
    }

    public boolean mayUseGuest(UUID guestId, String cookie) {
        var binding=db.sql("SELECT customer_id,account_session_id FROM public.customer_sessions WHERE id=:id")
                .param("id",guestId).query((r,i)->new Binding(r.getObject("customer_id",UUID.class),r.getObject("account_session_id",UUID.class)))
                .optional().orElse(null);
        if (binding==null) return false;
        if (binding.customerId()==null) return true;
        var login=resolve(cookie);
        return login!=null && binding.customerId().equals(login.account().id()) && binding.loginId().equals(login.sessionId());
    }

    static String canonical(String value) { return value == null ? null : value.strip().toLowerCase(Locale.ROOT); }
    static boolean validPassword(String value) {
        return value != null && value.codePointCount(0,value.length()) >= 8 && value.getBytes(StandardCharsets.UTF_8).length <= 72
                && value.codePoints().noneMatch(cp -> cp == 0 || cp >= 0xD800 && cp <= 0xDFFF);
    }
    static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException("Token digest unavailable"); }
    }
    private static Account account(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Account(r.getObject("id",UUID.class),r.getString("full_name"),r.getString("username"),r.getString("email"),
                r.getBoolean("is_active"),r.getObject("created_at",OffsetDateTime.class).toInstant(),r.getObject("updated_at",OffsetDateTime.class).toInstant());
    }
    public record Account(UUID id,String fullName,String username,String email,boolean active,Instant createdAt,Instant updatedAt) { }
    public record Login(UUID sessionId, Account account, Instant expiresAt) { }
    public record Issued(String token, Login login) { @Override public String toString() { return "CustomerSession[redacted]"; } }
    private record LoginRow(Account account,String hash) { @Override public String toString() { return "LoginRow[redacted]"; } }
    private record Guest(UUID id, UUID customerId) { }
    private record Binding(UUID customerId, UUID loginId) { }
    public static final class Invalid extends RuntimeException {
        public final String field;
        Invalid(String field,String message) { super(message); this.field=field; }
    }
    public static final class DuplicateAccount extends RuntimeException { }
    public static final class BadCredentials extends RuntimeException { }
    public static final class GuestNotOwned extends RuntimeException { }
}
