package io.github.ltacode.aichatbot;

import javax.sql.DataSource;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("foundation")
class LocalFoundationContextTest {

    @DynamicPropertySource
    static void unusedDatabaseConfiguration(DynamicPropertyRegistry properties) {
        properties.add("DB_URL", () -> "jdbc:postgresql://127.0.0.1:1/foundation_unused");
        properties.add("DB_USERNAME", () -> "foundation_unused");
        properties.add("DB_PASSWORD", () -> UUID.randomUUID().toString());
    }

    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment environment;

    @Test
    void foundationIgnoresDatabaseVariablesAndDoesNotInitializePersistence() {
        assertThat(environment.getActiveProfiles()).containsExactly("foundation");
        assertThat(environment.getProperty("server.address")).isEqualTo("127.0.0.1");
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("none");
        assertThat(environment.getProperty("spring.sql.init.mode")).isEqualTo("never");
        assertThat(context.getBeansOfType(DataSource.class)).isEmpty();
        assertThat(context.getBeansOfType(EntityManagerFactory.class)).isEmpty();
        assertThat(context.getBeansOfType(Flyway.class)).isEmpty();
    }
}
