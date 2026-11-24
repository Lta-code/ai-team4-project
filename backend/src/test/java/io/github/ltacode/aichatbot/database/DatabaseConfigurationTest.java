package io.github.ltacode.aichatbot.database;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import io.github.ltacode.aichatbot.AiChatbotApplication;

import static org.assertj.core.api.Assertions.assertThat;

class DatabaseConfigurationTest {

    static Stream<Arguments> missingOrBlankConfiguration() {
        return Stream.of("DB_URL", "DB_USERNAME", "DB_PASSWORD")
                .flatMap(key -> Stream.of(Arguments.of(key, null), Arguments.of(key, "")));
    }

    @ParameterizedTest
    @MethodSource("missingOrBlankConfiguration")
    void rejectsMissingOrBlankVariableBeforeConnecting(String key, String value) {
        Map<String, String> properties = unusedConfiguration();
        if (value == null) {
            properties.remove(key);
        } else {
            properties.put(key, value);
        }
        runner(properties).run(context -> {
            assertThat(context).hasFailed();
            if (key.equals("DB_URL") && "".equals(value)) {
                // Boot rejects an empty URL while constructing its DataSource, before our verifier.
                assertThat(causeMessages(context.getStartupFailure())).contains("suitable jdbc url");
            } else {
                assertThat(causeMessages(context.getStartupFailure())).contains(key);
            }
        });
    }

    static Stream<String> invalidUrls() {
        return Stream.of("not-a-jdbc-url",
                "jdbc:postgresql://127.0.0.1:5432/be07_unused?password=synthetic-forbidden",
                "jdbc:postgresql://synthetic:forbidden@127.0.0.1:5432/be07_unused");
    }

    @ParameterizedTest
    @MethodSource("invalidUrls")
    void rejectsInvalidUrlOrCredentialsInUrl(String url) {
        Map<String, String> properties = unusedConfiguration();
        properties.put("DB_URL", url);
        runner(properties).run(context -> {
            assertThat(context).hasFailed();
            assertThat(causeMessages(context.getStartupFailure()))
                    .contains("DB_URL must be a PostgreSQL host/database JDBC URL without credentials")
                    .doesNotContain(url);
        });
    }

    private ApplicationContextRunner runner(Map<String, String> properties) {
        return new ApplicationContextRunner()
                .withInitializer(context -> {
                    // Change this context's property sources, never the process environment.
                    context.getEnvironment().getPropertySources().replace(
                            StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                            new MapPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, Map.of()));
                    context.getEnvironment().setActiveProfiles("local");
                    TestPropertyValues.of(properties).applyTo(context);
                    new ConfigDataApplicationContextInitializer().initialize(context);
                })
                .withUserConfiguration(AiChatbotApplication.class);
    }

    private Map<String, String> unusedConfiguration() {
        return new HashMap<>(Map.of("DB_URL", "jdbc:postgresql://127.0.0.1:1/be07_unused",
                "DB_USERNAME", "be07_unused", "DB_PASSWORD", UUID.randomUUID().toString()));
    }

    private String causeMessages(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        for (Throwable current = failure; current != null; current = current.getCause()) {
            messages.append(current.getMessage()).append('\n');
        }
        return messages.toString();
    }
}
