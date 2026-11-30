package io.github.ltacode.aichatbot.database;

import io.github.ltacode.aichatbot.message.BotMessageCommitted;
import io.github.ltacode.aichatbot.message.CustomerMessageStored;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;

public final class Be43PostgresTarget {
    public static final String DATABASE = "ai_chatbot_be43_it";
    public static final String OPT_IN = "BE43_POSTGRES_IT";
    public static final String FIXTURE_PREFIX = "BE43_FIXTURE_";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DATABASE;

    private Be43PostgresTarget() {
    }

    public static boolean enabled() {
        return "true".equals(System.getenv(OPT_IN));
    }

    public static String database(String original) {
        return enabled() ? DATABASE : original;
    }

    public static String fixturePrefix(String original) {
        return enabled() ? FIXTURE_PREFIX : original;
    }

    public static void register(DynamicPropertyRegistry registry) {
        assertThat(System.getenv("DB_URL")).isEqualTo(URL);
        assertThat(System.getenv("DB_USERNAME")).isEqualTo(DATABASE + "_app");
        assertThat(System.getenv(FIXTURE_PREFIX + "USERNAME")).isEqualTo(DATABASE + "_fixture");
        assertThat(System.getenv(FIXTURE_PREFIX + "PASSWORD")).isNotBlank();
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> DATABASE + "_app");
        registry.add("spring.flyway.enabled", () -> false);
    }

    public static void requireV2(JdbcTemplate connection) {
        assertThat(connection.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid)) > 0
                FROM pg_constraint
                WHERE conrelid='public.intent_predictions'::regclass AND conname='ck_intent_predictions_intent'
                """, Boolean.class)).isTrue();
    }

    @TestConfiguration
    public static class Events {
        private final ConcurrentLinkedQueue<CustomerMessageStored> customers = new ConcurrentLinkedQueue<>();
        private final ConcurrentLinkedQueue<BotMessageCommitted> bots = new ConcurrentLinkedQueue<>();

        @TransactionalEventListener
        public void customer(CustomerMessageStored event) {
            customers.add(event);
        }

        @EventListener
        public void bot(BotMessageCommitted event) {
            bots.add(event);
        }

        public List<CustomerMessageStored> customers(UUID conversation) {
            return customers.stream().filter(event -> event.conversationId().equals(conversation)).toList();
        }

        public List<BotMessageCommitted> bots(UUID conversation) {
            return bots.stream().filter(event -> event.conversationId().equals(conversation)).toList();
        }
    }
}
