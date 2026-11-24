package io.github.ltacode.aichatbot;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

import io.github.ltacode.aichatbot.health.HealthController;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("foundation")
class ApplicationContextTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment environment;

    @Test
    void loadsEntryPointAndHealthComponent() {
        assertThat(context.getBean(AiChatbotApplication.class)).isNotNull();
        assertThat(context.getBean(HealthController.class)).isNotNull();
    }

    @Test
    void usesFoundationProfileWithoutDatabaseEnabledProfiles() {
        assertThat(environment.getActiveProfiles()).containsExactly("foundation");
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("none");
        assertThat(environment.getProperty("spring.sql.init.mode")).isEqualTo("never");
    }

    @Test
    void hasNoPersistenceOrMigrationBeans() {
        assertThat(context.getBeansOfType(DataSource.class)).isEmpty();
        assertThat(context.getBeansOfType(EntityManagerFactory.class)).isEmpty();
        assertThat(context.getBeansOfType(Flyway.class)).isEmpty();
    }
}
