package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.intent.IntentCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@Profile("(local | test) & !migration")
class AdminFaqRepository {
    private static final String COLUMNS = "id, intent_code, subtopic, question, answer_template, is_active, updated_at";
    private static final String FIND = "SELECT " + COLUMNS + " FROM public.faqs";
    private final JdbcClient jdbc;

    AdminFaqRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Row> list(String q, IntentCode intent, String subtopic, Boolean active, int limit, long offset) {
        var sql = new StringBuilder(FIND).append(" WHERE TRUE");
        var params = new HashMap<String, Object>();
        add(sql, params, " AND intent_code = :intent", "intent", intent == null ? null : intent.name());
        add(sql, params, " AND subtopic = :subtopic", "subtopic", subtopic);
        add(sql, params, " AND is_active = :active", "active", active);
        add(sql, params, """
                 AND strpos(normalize(lower(normalize(question, NFC)), NFC) COLLATE "C",
                            normalize(lower(normalize(CAST(:q AS text), NFC)), NFC) COLLATE "C") > 0
                """, "q", q);
        sql.append(" ORDER BY updated_at ASC, id ASC LIMIT :limit OFFSET :offset");
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql(sql.toString()).params(params).query(AdminFaqRepository::row).list();
    }

    Row insert(Fields fields) {
        return bind(jdbc.sql("""
                INSERT INTO public.faqs(intent_code, subtopic, question, answer_template, is_active)
                VALUES (:intent, :subtopic, :question, :answer, :active)
                RETURNING
                """ + COLUMNS), fields).query(AdminFaqRepository::row).single();
    }

    Optional<Row> lock(UUID id) {
        return jdbc.sql(FIND + " WHERE id = :id FOR NO KEY UPDATE").param("id", id)
                .query(AdminFaqRepository::row).optional();
    }

    Row update(UUID id, Fields fields) {
        return bind(jdbc.sql("""
                UPDATE public.faqs
                SET intent_code = :intent, subtopic = :subtopic, question = :question,
                    answer_template = :answer, is_active = :active,
                    updated_at = GREATEST(statement_timestamp(), updated_at + INTERVAL '1 microsecond')
                WHERE id = :id
                RETURNING
                """ + COLUMNS).param("id", id), fields).query(AdminFaqRepository::row).single();
    }

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec statement, Fields fields) {
        return statement.param("intent", fields.intentCode().name()).param("subtopic", fields.subtopic())
                .param("question", fields.question()).param("answer", fields.answerTemplate()).param("active", fields.active());
    }

    private static void add(StringBuilder sql, Map<String, Object> params, String condition, String name, Object value) {
        if (value != null) {
            sql.append(condition);
            params.put(name, value);
        }
    }

    private static Row row(ResultSet rs, int index) throws SQLException {
        return new Row(rs.getObject("id", UUID.class),
                new Fields(IntentCode.valueOf(rs.getString("intent_code")), rs.getString("subtopic"),
                        rs.getString("question"), rs.getString("answer_template"), rs.getBoolean("is_active")),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    record Fields(IntentCode intentCode, String subtopic, String question, String answerTemplate, Boolean active) { }

    record Row(UUID id, Fields fields, Instant updatedAt) { }
}
