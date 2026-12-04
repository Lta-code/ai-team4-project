package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestSessionService;
import jakarta.persistence.EntityManagerFactory;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.flywaydb.core.Flyway;
import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.*;

/** Uses a runtime-role clone on the disposable cluster; never accepts Owner database URL. */
@EnabledIfEnvironmentVariable(named="FP34_ISOLATED_PG",matches="true")
@SpringBootTest(classes={AiChatbotApplication.class,StructuredRuntimeRoleIT.Events.class},properties={
        "chatbot.ai-processing.enabled=false","chatbot.guest.ttl=PT2H","spring.flyway.enabled=false"})
@ActiveProfiles("test")
class StructuredRuntimeRoleIT {
    static final String URL="jdbc:postgresql://127.0.0.1:55434/fp34_isolated";
    public static class Sql implements StatementInspector {
        static final List<String> statements=new CopyOnWriteArrayList<>();
        public String inspect(String sql) { statements.add(sql);return sql; }
    }
    @TestConfiguration static class Events {
        static final List<BotMessageCommitted> committed=new CopyOnWriteArrayList<>();
        @EventListener public void event(BotMessageCommitted e) { committed.add(e); }
    }
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        var flyway=Flyway.configure().dataSource(URL,"fp34_owner","").cleanDisabled(true).load();
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();assertThat(flyway.info().applied()).hasSize(4);
        r.add("DB_URL",()->URL);r.add("DB_USERNAME",()->"ai_chatbot_app");r.add("DB_PASSWORD",()->"isolated-test-only");
        r.add("spring.datasource.url",()->URL);r.add("spring.datasource.username",()->"ai_chatbot_app");r.add("spring.datasource.password",()->"");
        r.add("spring.jpa.properties.hibernate.session_factory.statement_inspector",()->Sql.class.getName());
    }
    @Autowired GuestSessionService guests;
    @Autowired CustomerMessageService customer;
    @Autowired MessageHistoryService history;
    @Autowired BotReplyPersistence replies;
    @Autowired JdbcTemplate runtime;
    @Autowired EntityManagerFactory emf;
    final JdbcTemplate owner=new JdbcTemplate(new DriverManagerDataSource(URL,"fp34_owner",""));
    record Fixture(UUID cid,UUID source,GuestPrincipal principal) { }
    Fixture fixture() {
        assertThat(runtime.queryForObject("SELECT current_user",String.class)).isEqualTo("ai_chatbot_app");
        var g=guests.create();
        var sid=runtime.queryForObject("SELECT customer_session_id FROM conversations WHERE id=?",UUID.class,g.conversationId());
        var principal=new GuestPrincipal(sid);
        var source=customer.send(g.conversationId(),principal,new CustomerMessageRequest(UUID.randomUUID(),"QA runtime-role source"));
        return new Fixture(g.conversationId(),source.message().messageId(),principal);
    }
    BotResponseMetadata snapshot() {
        return new BotResponseMetadata(1,"PRODUCT",List.of(new BotResponseMetadata.ProductSnapshot(UUID.randomUUID(),"FP-001","Fixture áo thun","ao_thun",
                new java.math.BigDecimal("249000"),80,List.of("đen"),List.of("L"),new BotResponseMetadata.MatchedVariant("đen","L",17))),
                List.of(new BotResponseMetadata.QuickReply("Chất liệu","FP-001 có chất liệu gì?")),new BotResponseMetadata.ResultInfo(1,1,false));
    }
    @Test void runtimeInsertDedupHistoryAndDirectMetadataUpdateDenied() {
        var f=fixture();var snapshot=snapshot();int events=Events.committed.size();Sql.statements.clear();
        assertThat(replies.persist(f.cid,f.source,"QA runtime reply",snapshot)).isEqualTo(BotReplyPersistence.Outcome.CREATED);
        assertThat(Sql.statements).noneMatch(s->s.startsWith("update messages "));
        var dto=history.read(f.cid,f.principal,0,50).messages().getLast();
        assertThat(dto.suggestedProducts()).isEqualTo(snapshot.suggestedProducts());assertThat(dto.content()).isEqualTo("QA runtime reply");
        assertThat(history.read(f.cid,f.principal,0,50).messages().getFirst().metadataVersion()).isNull();
        assertThat(replies.persist(f.cid,f.source,dto.content(),snapshot)).isEqualTo(BotReplyPersistence.Outcome.ALREADY_EXISTS);
        assertThat(replies.persist(f.cid,f.source,dto.content(),null)).isEqualTo(BotReplyPersistence.Outcome.CONFLICT);
        assertThat(Events.committed).hasSize(events+1);
        assertThatThrownBy(()->runtime.update("UPDATE messages SET response_metadata=NULL WHERE id=?",dto.messageId())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(history.read(f.cid,f.principal,0,50).messages()).hasSize(2);
    }
    @Test void authorizedLegacyUpdateExcludesImmutableMetadataAndKeepsSnapshot() throws Exception {
        var f=fixture();var snapshot=snapshot();replies.persist(f.cid,f.source,"Original content",snapshot);
        var dto=history.read(f.cid,f.principal,1,1).messages().getFirst();Sql.statements.clear();
        // Runtime baseline has no message UPDATE rights. Use already-authorized isolated owner, without new grants.
        try(var connection=DriverManager.getConnection(URL,"fp34_owner","");
            var session=emf.unwrap(SessionFactory.class).withOptions().connection(connection).openSession()) {
            var tx=session.beginTransaction();var entity=session.find(Message.class,dto.messageId());
            entity.setContent("Authorized isolated legacy content update");entity.setResponseMetadata(null);tx.commit();
        }
        assertThat(Sql.statements.stream().filter(s->s.startsWith("update messages ")).toList()).hasSize(1)
                .allSatisfy(s->assertThat(s).doesNotContain("response_metadata"));
        var fresh=history.read(f.cid,f.principal,1,1).messages().getFirst();
        assertThat(fresh.content()).isEqualTo("Authorized isolated legacy content update");
        assertThat(fresh.suggestedProducts()).isEqualTo(dto.suggestedProducts());assertThat(fresh.quickReplyActions()).isEqualTo(dto.quickReplyActions());
    }
    @Test void runtimeInsertFailureStillRollsBackCounterSnapshotAndEvent() {
        var f=fixture();int before=Events.committed.size();
        owner.execute("ALTER TABLE messages ADD CONSTRAINT ck_fp34_runtime_fault CHECK(content<>'QA_RUNTIME_ROLLBACK')");
        try { assertThatThrownBy(()->replies.persist(f.cid,f.source,"QA_RUNTIME_ROLLBACK",snapshot())).isInstanceOf(RuntimeException.class); }
        finally { owner.execute("ALTER TABLE messages DROP CONSTRAINT ck_fp34_runtime_fault"); }
        assertThat(runtime.queryForObject("SELECT last_message_seq FROM conversations WHERE id=?",Long.class,f.cid)).isEqualTo(1);
        assertThat(history.read(f.cid,f.principal,0,50).messages()).hasSize(1);assertThat(Events.committed).hasSize(before);
    }
}
