package io.github.ltacode.aichatbot.database;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.postgresql.util.PSQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlywayMigrationIT {
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_test";
    private static final String MIGRATOR = "ai_chatbot_test_migrator";
    private static final String RUNTIME = "ai_chatbot_test_app";
    private static final String BASELINE_VERSION = "1";
    private static final int BASELINE_CHECKSUM = 159877715;
    private CanonicalSchemaManifest manifest;

    @BeforeAll
    void guardTestOnlyIdentity() throws Exception {
        assertThat(required("DB_URL")).isEqualTo(URL);
        assertThat(required("DB_USERNAME")).isEqualTo(RUNTIME);
        assertThat(required("FLYWAY_USER")).isEqualTo(MIGRATOR);
        try (Connection connection = migrator(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT current_database(), current_user, current_schema()")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString(1)).isEqualTo("ai_chatbot_test");
            assertThat(result.getString(2)).isEqualTo(MIGRATOR);
            assertThat(result.getString(3)).isEqualTo("public");
            assertV1History(history(connection));
        }
        manifest = new CanonicalSchemaManifest();
    }

    @Test
    @Order(1)
    void validatesAppliedMigration() throws Exception {
        Flyway flyway = flyway();
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
        try (Connection connection = migrator()) {
            JsonNode rows = history(connection);
            assertV1History(rows);
            JsonNode row = rows.get(0);
            assertThat(flyway.info().applied()).hasSize(1);
            assertThat(flyway.info().applied()[0].getChecksum()).isEqualTo(row.path("checksum").intValue());
            System.out.println("BE08 test Flyway history=" + rows);
        }
    }

    @Test
    @Order(2)
    void exactTablesColumnsTypesNullabilityAndDefaultsMatchCanonicalSource() throws Exception {
        try (Connection connection = migrator()) {
            manifest.verifyTablesAndColumns(connection, manifest.snapshot(connection), MIGRATOR);
        }
    }

    @Test
    @Order(3)
    void everyPrimaryForeignUniqueAndCheckConstraintMatchesCanonicalSource() throws Exception {
        try (Connection connection = migrator()) {
            manifest.verifyConstraints(connection, manifest.snapshot(connection));
        }
    }

    @Test
    @Order(4)
    void explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates() throws Exception {
        try (Connection connection = migrator()) {
            manifest.verifyIndexes(connection, manifest.snapshot(connection));
        }
    }

    @Test
    @Order(5)
    void runtimeUsesApprovedDmlScopeAndCannotModifyMigrationHistory() throws Exception {
        try (Connection connection = runtime()) {
            for (String table : manifest.tables()) {
                JsonNode rights = manifest.read(connection, "SELECT json_build_object('select',has_table_privilege(current_user,'public."
                        + table + "','SELECT'),'insert',has_table_privilege(current_user,'public." + table
                        + "','INSERT'),'write',has_table_privilege(current_user,'public." + table
                        + "','UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER'),'owner',(SELECT pg_get_userbyid(relowner)"
                        + " FROM pg_class WHERE oid='public." + table + "'::regclass))");
                assertThat(rights.path("select").asBoolean()).isTrue();
                assertThat(rights.path("insert").asBoolean()).isTrue();
                assertThat(rights.path("write").asBoolean()).isFalse();
                assertThat(rights.path("owner").asText()).isEqualTo(MIGRATOR);
                assertThat(count(connection, table)).isZero();
            }
            JsonNode rights = manifest.read(connection, """
                    SELECT json_build_object('history',has_table_privilege(current_user,'public.flyway_schema_history',
                    'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER'),
                    'create',has_schema_privilege(current_user,'public','CREATE'),
                    'peer',has_database_privilege(current_user,'ai_chatbot_dev','CONNECT'))
                    """);
            for (String key : new String[]{"history", "create", "peer"}) assertThat(rights.path(key).asBoolean()).isFalse();
        }
    }

    @Test
    @Order(6)
    void rerunExecutesZeroMigrationsAndPreservesHistoryAndSchema() throws Exception {
        try (Connection connection = migrator()) {
            JsonNode beforeHistory = history(connection);
            assertV1History(beforeHistory);
            JsonNode beforeSchema = manifest.snapshot(connection);
            assertThat(flyway().migrate().migrationsExecuted).isZero();
            assertThat(history(connection)).isEqualTo(beforeHistory);
            assertThat(manifest.snapshot(connection)).isEqualTo(beforeSchema);
            assertThat(flyway().validateWithResult().validationSuccessful).isTrue();
            System.out.println("BE08 rerun: migrationsExecuted=0, identical history and catalog inventory");
        }
    }

    @Test
    @Order(7)
    void duplicateSkuIsRejectedByUniqueConstraintAndRolledBack() throws Exception {
        rejected("23505", "products_sku_key", connection -> {
            String sku = UUID.randomUUID().toString();
            execute(connection, "INSERT INTO products(sku,name) VALUES (?,?)", sku, "Synthetic constraint fixture");
            execute(connection, "INSERT INTO products(sku,name) VALUES (?,?)", sku, "Synthetic constraint fixture");
        });
    }

    @Test
    @Order(8)
    void missingCustomerSessionIsRejectedByForeignKeyAndRolledBack() throws Exception {
        rejected("23503", "conversations_customer_session_id_fkey", connection ->
                execute(connection, "INSERT INTO conversations(customer_session_id) VALUES (?)", UUID.randomUUID()));
    }

    @Test
    @Order(9)
    void negativeProductPriceIsRejectedByCheckAndRolledBack() throws Exception {
        rejected("23514", "ck_products_price", connection ->
                execute(connection, "INSERT INTO products(sku,name,price) VALUES (?,?,-1)",
                        UUID.randomUUID().toString(), "Synthetic fixture"));
    }

    @Test
    @Order(10)
    void crossConversationReplyIsRejectedByCompositeForeignKeyAndRolledBack() throws Exception {
        rejected("23503", "fk_messages_reply_same_conversation", connection -> {
            UUID session = session(connection), first = UUID.randomUUID(), second = UUID.randomUUID(), original = UUID.randomUUID();
            execute(connection, "INSERT INTO conversations(id,customer_session_id) VALUES (?,?),(?,?)", first, session, second, session);
            execute(connection, "INSERT INTO messages(id,conversation_id,client_message_id,sequence_no,sender_type,content)"
                    + " VALUES (?,?,?,1,'BOT','Synthetic fixture')", original, first, UUID.randomUUID());
            execute(connection, "INSERT INTO messages(conversation_id,replied_to_message_id,client_message_id,sequence_no,sender_type,content)"
                    + " VALUES (?,?,?,1,'BOT','Synthetic fixture')", second, original, UUID.randomUUID());
        });
    }

    @Test
    @Order(11)
    void secondActiveModelIsRejectedByPartialUniqueIndexAndRolledBack() throws Exception {
        rejected("23505", "uq_model_versions_single_active", connection -> {
            execute(connection, "INSERT INTO model_versions(version,active) VALUES (?,true)", UUID.randomUUID().toString());
            execute(connection, "INSERT INTO model_versions(version,active) VALUES (?,true)", UUID.randomUUID().toString());
        });
    }

    @Test
    @Order(12)
    void duplicateActiveFaqIsRejectedByPartialUniqueIndexAndRolledBack() throws Exception {
        rejected("23505", "uq_faqs_active_intent_subtopic", connection -> {
            String topic = UUID.randomUUID().toString();
            execute(connection, "INSERT INTO faqs(intent_code,subtopic,question,answer_template) VALUES ('SHIPPING_POLICY',?,'Synthetic?','Synthetic answer')", topic);
            execute(connection, "INSERT INTO faqs(intent_code,subtopic,question,answer_template) VALUES ('SHIPPING_POLICY',?,'Synthetic?','Synthetic answer')", topic);
        });
    }

    @AfterAll
    void allFixturesWereRolledBackAndSaveActualMetadataEvidence() throws Exception {
        if (manifest == null) {
            return; // Preflight failed before any fixture could run.
        }
        try (Connection connection = migrator()) {
            for (String table : manifest.tables()) assertThat(count(connection, table)).isZero();
            Path output = Path.of("target/be08-test-schema.json");
            new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(output.toFile(), manifest.snapshot(connection));
            System.out.println("BE08 fixture rollback verified: all10 business tables contain0 rows");
        }
    }

    private void rejected(String state, String constraint, SqlFixture fixture) throws Exception {
        try (Connection connection = migrator()) {
            connection.setAutoCommit(false);
            try {
                SQLException failure = assertThrows(SQLException.class, () -> fixture.run(connection));
                assertThat(failure.getSQLState()).isEqualTo(state);
                assertThat((Throwable) failure).isInstanceOf(PSQLException.class);
                assertThat(((PSQLException) failure).getServerErrorMessage().getConstraint()).isEqualTo(constraint);
                System.out.printf("BE08 constraint=%s SQLSTATE=%s%n", constraint, state);
            } finally {
                // The connection is aborted after a violation; never continue work before rollback.
                connection.rollback();
            }
        }
        try (Connection connection = runtime()) {
            for (String table : manifest.tables()) assertThat(count(connection, table)).isZero();
        }
    }

    private UUID session(Connection connection) throws SQLException {
        UUID id = UUID.randomUUID();
        execute(connection, "INSERT INTO customer_sessions(id,public_token_hash,expires_at) VALUES (?,?,CURRENT_TIMESTAMP+interval '1 hour')",
                id, UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
        return id;
    }

    private void execute(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            statement.executeUpdate();
        }
    }

    private long count(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("SELECT count(*) FROM public." + table)) {
            result.next();
            return result.getLong(1);
        }
    }

    private JsonNode history(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT COALESCE(json_agg(row_to_json(h) ORDER BY installed_rank), '[]'::json)
                     FROM public.flyway_schema_history h
                     """)) {
            result.next();
            return new ObjectMapper().readTree(result.getString(1));
        }
    }

    private void assertV1History(JsonNode rows) {
        assertThat(rows.isArray()).isTrue();
        assertThat(rows.size()).as("Shared test DB must already have exactly the canonical V1 applied").isEqualTo(1);
        JsonNode row = rows.get(0);
        assertThat(row.path("version").asText()).isEqualTo(BASELINE_VERSION);
        assertThat(row.path("script").asText()).isEqualTo("V1__init_ai_chatbot.sql");
        assertThat(row.path("type").asText()).isEqualTo("SQL");
        assertThat(row.path("success").asBoolean()).isTrue();
        assertThat(row.path("installed_by").asText()).isEqualTo(MIGRATOR);
        assertThat(row.path("checksum").asInt()).isEqualTo(BASELINE_CHECKSUM);
    }

    private Flyway flyway() {
        return Flyway.configure().dataSource(URL, MIGRATOR, required("FLYWAY_PASSWORD"))
                .locations("classpath:db/migration").defaultSchema("public").schemas("public")
                .target(BASELINE_VERSION) // Never apply V2 or newer to the shared V1 fixture.
                .createSchemas(false).cleanDisabled(true).baselineOnMigrate(false).outOfOrder(false)
                .validateOnMigrate(true).validateMigrationNaming(true).load();
    }

    private Connection migrator() throws SQLException { return connect(MIGRATOR, required("FLYWAY_PASSWORD")); }
    private Connection runtime() throws SQLException { return connect(RUNTIME, required("DB_PASSWORD")); }

    private Connection connect(String role, String password) throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", role);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "3");
        properties.setProperty("socketTimeout", "5");
        return DriverManager.getConnection(URL, properties);
    }

    private String required(String name) {
        String value = System.getenv(name);
        assertThat(value).as(name + " required in postgres-it process environment").isNotBlank();
        return value;
    }

    @FunctionalInterface
    private interface SqlFixture { void run(Connection connection) throws SQLException; }
}
