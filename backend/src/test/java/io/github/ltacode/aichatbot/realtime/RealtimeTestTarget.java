package io.github.ltacode.aichatbot.realtime;

import io.github.ltacode.aichatbot.database.Be43PostgresTarget;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;

import static org.assertj.core.api.Assertions.assertThat;

final class RealtimeTestTarget {
    private final String database;
    private final String scope;

    private RealtimeTestTarget(String scope) {
        this.scope = scope;
        this.database = "ai_chatbot_" + scope.toLowerCase(java.util.Locale.ROOT) + "_it";
    }

    static RealtimeTestTarget forSuite(String dedicatedScope) {
        if ("BE37".equals(dedicatedScope) && Be43PostgresTarget.enabled()) {
            assertThat(System.getenv("BE39_REALTIME_TEST_TARGET")).isNotEqualTo("true");
            return new RealtimeTestTarget("BE43");
        }
        if ("true".equals(System.getenv("BE39_REALTIME_TEST_TARGET"))) {
            return new RealtimeTestTarget("BE39");
        }
        return switch (dedicatedScope) {
            case "BE36", "BE37", "BE38" -> new RealtimeTestTarget(dedicatedScope);
            default -> throw new IllegalStateException("Enable only the approved BE-39 test target explicitly");
        };
    }

    void register(DynamicPropertyRegistry properties) {
        if (!url().equals(System.getenv("DB_URL")) || !appRole().equals(System.getenv("DB_USERNAME"))
                || !fixtureRole().equals(System.getenv(scope + "_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use only the approved " + scope + " disposable database and identities");
        }
        properties.add("spring.datasource.url", this::url);
        properties.add("spring.datasource.username", this::appRole);
    }

    JdbcTemplate verifiedFixture(JdbcTemplate app) {
        var fixture = new JdbcTemplate(new DriverManagerDataSource(url(), fixtureRole(),
                System.getenv(scope + "_FIXTURE_PASSWORD")));
        verifyIdentity(app, appRole());
        verifyIdentity(fixture, fixtureRole());
        return fixture;
    }

    String evidenceDirectory() {
        return scope.toLowerCase(java.util.Locale.ROOT) + "-final";
    }

    private void verifyIdentity(JdbcTemplate connection, String role) {
        assertThat(connection.queryForObject("""
                SELECT current_database()||'/'||current_user||'/'||session_user||'/'||host(inet_server_addr())||':'||inet_server_port()
                """, String.class)).isEqualTo(database + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private String url() { return "jdbc:postgresql://127.0.0.1:5432/" + database; }
    private String appRole() { return database + "_app"; }
    private String fixtureRole() { return database + "_fixture"; }
}
