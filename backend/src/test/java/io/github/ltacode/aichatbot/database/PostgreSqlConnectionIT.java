package io.github.ltacode.aichatbot.database;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PostgreSqlConnectionIT {

    private static final String TEST_URL = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_test";
    private static final String TEST_ROLE = "ai_chatbot_test_app";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Environment environment;

    @Autowired
    private ApplicationContext context;

    private List<String> initialInventory;

    @BeforeAll
    void verifyIsolatedTargetAndCaptureInventory() throws SQLException {
        assertThat(environment.getRequiredProperty("DB_URL")).isEqualTo(TEST_URL);
        assertThat(environment.getRequiredProperty("DB_USERNAME")).isEqualTo(TEST_ROLE);
        assertThat(context.getBeansOfType(DataSource.class)).hasSize(1);
        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        // BE-09 activates ORM validation in the real database profile.
        assertThat(context.getBeansOfType(EntityManagerFactory.class)).hasSize(1);
        assertThat(context.getBean(EntityManagerFactory.class).getMetamodel().getEntities()).hasSize(10);
        assertThat(context.getBeansOfType(Flyway.class)).isEmpty();
        initialInventory = inventory();
        // BE-08 intentionally replaces the BE-07 empty-schema precondition.
        // FlywayMigrationIT verifies the exact canonical definitions separately.
        assertThat(initialInventory).contains("schema:public", "object:public.flyway_schema_history:r");
        assertThat(initialInventory.stream().filter(item -> item.endsWith(":r"))).hasSize(11);
    }

    @Test
    @Order(1)
    void springManagedPoolExecutesSqlOnExpectedPostgreSqlIdentity() throws SQLException {
        Connection borrowed = dataSource.getConnection();
        try (Connection connection = borrowed;
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT 1, current_database(), current_user, current_setting('server_version')")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getInt(1)).isEqualTo(1);
            assertThat(result.getString(2)).isEqualTo("ai_chatbot_test");
            assertThat(result.getString(3)).isEqualTo(TEST_ROLE);
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
            assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(17);
            assertThat(connection.getMetaData().getDriverVersion()).isEqualTo("42.7.11");
            System.out.printf("BE07 SQL result=1 database=%s role=%s server=%s driver=%s%n",
                    result.getString(2), result.getString(3), result.getString(4),
                    connection.getMetaData().getDriverVersion());
        }
        assertThat(borrowed.isClosed()).isTrue();
        assertThat(((HikariDataSource) dataSource).getHikariPoolMXBean().getActiveConnections()).isZero();
    }

    @Test
    @Order(2)
    void runtimeRoleHasOnlyRequiredProjectPrivileges() throws SQLException {
        String query = "SELECT rolcanlogin, rolsuper, rolcreatedb, rolcreaterole, rolreplication, rolbypassrls, "
                + "(SELECT count(*) FROM pg_auth_members WHERE member=r.oid), "
                + "has_database_privilege(current_user,current_database(),'CREATE'), "
                + "has_database_privilege(current_user,current_database(),'TEMP'), "
                + "has_schema_privilege(current_user,'public','USAGE'), "
                + "has_schema_privilege(current_user,'public','CREATE'), "
                + "(SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname=current_database()) "
                + "FROM pg_roles r WHERE rolname=current_user";
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(query)) {
            assertThat(result.next()).isTrue();
            assertThat(result.getBoolean(1)).isTrue();
            for (int column = 2; column <= 6; column++) {
                assertThat(result.getBoolean(column)).isFalse();
            }
            assertThat(result.getInt(7)).isZero();
            assertThat(result.getBoolean(8)).isFalse();
            assertThat(result.getBoolean(9)).isFalse();
            assertThat(result.getBoolean(10)).isTrue();
            assertThat(result.getBoolean(11)).isFalse();
            assertThat(result.getString(12)).isEqualTo("postgres");
        }
    }

    @Test
    @Order(3)
    void wrongPasswordIsRejectedByAuthentication() {
        rejected("wrong-password", TEST_URL, TEST_ROLE, UUID.randomUUID().toString(), "28P01");
    }

    @Test
    @Order(4)
    void unknownRoleIsRejectedByAuthentication() {
        rejected("wrong-role", TEST_URL, "be07_missing_role", password(), "28P01");
    }

    @Test
    @Order(5)
    void missingDatabaseIsNotCreatedOrReplaced() {
        rejected("missing-database", TEST_URL.replace("ai_chatbot_test", "be07_missing_database"),
                TEST_ROLE, password(), "3D000");
    }

    @Test
    @Order(6)
    void unavailableLoopbackEndpointFailsWithinBoundedTime() throws Exception {
        int unusedPort;
        try (ServerSocket reservation = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            unusedPort = reservation.getLocalPort();
        }
        long start = System.nanoTime();
        rejected("unavailable-endpoint", "jdbc:postgresql://127.0.0.1:" + unusedPort + "/ai_chatbot_test",
                TEST_ROLE, password(), "08001");
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(elapsedMs).isLessThan(15_000);
        System.out.printf("BE07 unavailable endpoint elapsedMs=%d%n", elapsedMs);
    }

    @Test
    @Order(7)
    void testRoleCannotConnectToDevelopmentDatabase() {
        rejected("cross-project-db", TEST_URL.replace("ai_chatbot_test", "ai_chatbot_dev"),
                TEST_ROLE, password(), "42501");
    }

    @Test
    @Order(8)
    void standardAutoConfigurationDefersPoolStartupUntilConnectionIsRequested() {
        // This diagnostic uses the real Boot-created pool, not the application verifier.
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class))
                .withPropertyValues("spring.datasource.url=" + TEST_URL,
                        "spring.datasource.username=" + TEST_ROLE,
                        "spring.datasource.password=" + password())
                .run(diagnostic -> {
                    assertThat(diagnostic).hasNotFailed();
                    HikariDataSource pool = diagnostic.getBean(HikariDataSource.class);
                    assertThat(pool.getHikariPoolMXBean()).isNull();
                    try (Connection connection = pool.getConnection()) {
                        assertThat(connection.isValid(3)).isTrue();
                    }
                    assertThat(pool.getHikariPoolMXBean()).isNotNull();
                });
    }

    @AfterAll
    void schemaRemainsUnchanged() throws SQLException {
        assertThat(inventory()).isEqualTo(initialInventory);
        System.out.println("BE08 migrated catalog unchanged by the8 connection regression tests");
    }

    private List<String> inventory() throws SQLException {
        String query = "SELECT 'schema:'||nspname AS item FROM pg_namespace "
                + "WHERE nspname !~ '^pg_' AND nspname<>'information_schema' UNION ALL "
                + "SELECT 'object:'||n.nspname||'.'||c.relname||':'||c.relkind::text FROM pg_class c "
                + "JOIN pg_namespace n ON n.oid=c.relnamespace "
                + "WHERE n.nspname !~ '^pg_' AND n.nspname<>'information_schema' ORDER BY item";
        List<String> items = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(query)) {
            while (result.next()) {
                items.add(result.getString(1));
            }
        }
        return items;
    }

    private void rejected(String scenario, String url, String user, String secret, String expectedState) {
        Properties properties = new Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", secret);
        properties.setProperty("connectTimeout", "2");
        properties.setProperty("socketTimeout", "3");
        try (Connection unexpected = DriverManager.getConnection(url, properties)) {
            throw new AssertionError("Expected PostgreSQL connection rejection: " + scenario);
        } catch (SQLException failure) {
            assertThat(failure.getSQLState()).isEqualTo(expectedState);
            System.out.printf("BE07 negative scenario=%s SQLSTATE=%s%n", scenario, failure.getSQLState());
        }
    }

    private String password() {
        return environment.getRequiredProperty("DB_PASSWORD");
    }
}
