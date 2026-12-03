package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestSessionService;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.*;

/** Dedicated disposable local cluster only. Never accepts Owner DB credentials/URL. */
@EnabledIfEnvironmentVariable(named="FP34_ISOLATED_PG",matches="true")
@SpringBootTest(classes={AiChatbotApplication.class,StructuredPersistenceIT.Probes.class},properties={
        "chatbot.ai-processing.enabled=false","chatbot.guest.ttl=PT2H","spring.flyway.enabled=false"})
@ActiveProfiles("test")
class StructuredPersistenceIT {
    static final String URL="jdbc:postgresql://127.0.0.1:55434/fp34_isolated";
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        var flyway=Flyway.configure().dataSource(URL,"fp34_owner","").cleanDisabled(true).load();
        flyway.migrate();assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
        assertThat(flyway.info().applied()).hasSize(4);
        r.add("spring.datasource.url",()->URL);r.add("spring.datasource.username",()->"fp34_owner");r.add("spring.datasource.password",()->"");
        r.add("DB_URL",()->URL);r.add("DB_USERNAME",()->"fp34_owner");r.add("DB_PASSWORD",()->"isolated-test-only");
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired GuestSessionService guests;
    @Autowired CustomerMessageService customer;
    @Autowired BotReplyPersistence replies;
    @Autowired MessageRepository messages;
    @Autowired MessageHistoryService history;
    record Fixture(UUID cid,GuestPrincipal principal,UUID source) { }
    Fixture fixture() {
        var guest=guests.create();
        var sid=jdbc.queryForObject("SELECT customer_session_id FROM conversations WHERE id=?",UUID.class,guest.conversationId());
        var principal=new GuestPrincipal(sid);
        var ack=customer.send(guest.conversationId(),principal,new CustomerMessageRequest(UUID.randomUUID(),"QA structured source"));
        return new Fixture(guest.conversationId(),principal,ack.message().messageId());
    }
    BotResponseMetadata snapshot() {
        return new BotResponseMetadata(1,"PRODUCT",List.of(new BotResponseMetadata.ProductSnapshot(UUID.randomUUID(),"FP-001","Fixture áo thun","ao_thun",
                new java.math.BigDecimal("249000"),80,List.of("đen"),List.of("L"),new BotResponseMetadata.MatchedVariant("đen","L",17))),
                List.of(new BotResponseMetadata.QuickReply("Chất liệu","FP-001 có chất liệu gì?")),new BotResponseMetadata.ResultInfo(1,1,false));
    }
    @Test void atomicRoundTripSnapshotPaginationAndIdempotentRetry() {
        var f=fixture();var snapshot=snapshot();int before=Probes.events.size();
        assertThat(replies.persist(f.cid,f.source,"Giá 249000; tồn tổng80; đen/L17",snapshot)).isEqualTo(BotReplyPersistence.Outcome.CREATED);
        var page=history.read(f.cid,f.principal,1,1);assertThat(page.messages()).hasSize(1);assertThat(page.nextSeq()).isEqualTo("2");
        var dto=page.messages().getFirst();assertThat(dto.suggestedProducts()).isEqualTo(snapshot.suggestedProducts());
        assertThat(dto.quickReplyActions()).isEqualTo(snapshot.quickReplies());assertThat(Probes.events).hasSize(before+1);
        // Change an isolated source catalog fixture: history must never re-query/rebuild a snapshot.
        var card=snapshot.suggestedProducts().getFirst();
        jdbc.update("INSERT INTO products(id,sku,name,price) VALUES (?,?,?,?)",card.id(),card.sku(),card.name(),card.price());
        jdbc.update("UPDATE products SET price=999000 WHERE id=?",card.id());
        assertThat(history.read(f.cid,f.principal,1,50).messages().getFirst().suggestedProducts().getFirst().price()).isEqualByComparingTo("249000");
        assertThat(replies.persist(f.cid,f.source,dto.content(),snapshot)).isEqualTo(BotReplyPersistence.Outcome.ALREADY_EXISTS);
        assertThat(replies.persist(f.cid,f.source,dto.content(),null)).isEqualTo(BotReplyPersistence.Outcome.CONFLICT);
        assertThat(messages.findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(f.cid,0L)).hasSize(2);
        assertThat(Probes.events).hasSize(before+1);
    }
    @Test void insertFailureRollsBackSequenceTextMetadataAndNotification() {
        var f=fixture();int before=Probes.events.size();
        // Isolated-only fault: reject a valid payload after the sequence update, during actual INSERT.
        jdbc.execute("ALTER TABLE messages ADD CONSTRAINT ck_fp34_forced_rollback CHECK(content<>'QA_FORCED_ROLLBACK')");
        try {
            assertThatThrownBy(()->replies.persist(f.cid,f.source,"QA_FORCED_ROLLBACK",snapshot())).isInstanceOf(RuntimeException.class);
        } finally { jdbc.execute("ALTER TABLE messages DROP CONSTRAINT ck_fp34_forced_rollback"); }
        assertThat(jdbc.queryForObject("SELECT last_message_seq FROM conversations WHERE id=?",Long.class,f.cid)).isEqualTo(1);
        assertThat(messages.findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(f.cid,0L)).hasSize(1);
        assertThat(Probes.events).hasSize(before);
    }
    @Test void actualPostgresConstraintsAndNewColumnPrivileges() throws Exception {
        var f=fixture();
        assertThatThrownBy(()->jdbc.update("UPDATE messages SET response_metadata='{}'::jsonb WHERE id=?",f.source)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->jdbc.update("INSERT INTO messages(conversation_id,client_message_id,sequence_no,sender_type,content,response_metadata) VALUES (?, ?,2,'BOT','bad','[]'::jsonb)",f.cid,UUID.randomUUID())).isInstanceOf(RuntimeException.class);
        assertThat(history.read(f.cid,f.principal,0,50).messages().getFirst().metadataVersion()).isNull();
        try(var c=DriverManager.getConnection(URL,"ai_chatbot_app","");var s=c.createStatement()) {
            try(var r=s.executeQuery("SELECT has_column_privilege(current_user,'messages','response_metadata','INSERT'),has_column_privilege(current_user,'messages','response_metadata','UPDATE')")) {
                assertThat(r.next()).isTrue();assertThat(r.getBoolean(1)).isTrue();assertThat(r.getBoolean(2)).isFalse();
            }
            assertThatThrownBy(()->s.executeUpdate("UPDATE messages SET response_metadata=NULL")).isInstanceOf(java.sql.SQLException.class);
        }
    }
    @Test void closedConversationSuppressesStructuredDeliveryAndCrossGuestHistoryDenied() {
        var f=fixture();var other=fixture();
        assertThatThrownBy(()->history.read(f.cid,other.principal,0,50)).isInstanceOf(MessageHistoryService.ConversationNotFound.class);
        jdbc.update("UPDATE conversations SET status='CLOSED' WHERE id=?",f.cid);
        assertThat(replies.persist(f.cid,f.source,"old prepared reply",snapshot())).isEqualTo(BotReplyPersistence.Outcome.STATE_SUPPRESSED);
        assertThat(messages.findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(f.cid,0L)).hasSize(1);
    }
    @TestConfiguration static class Probes {
        static final List<BotMessageCommitted> events=new CopyOnWriteArrayList<>();
        @EventListener public void bot(BotMessageCommitted event) { events.add(event); }
    }
}
