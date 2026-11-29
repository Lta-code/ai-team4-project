package io.github.ltacode.aichatbot.ml;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static io.github.ltacode.aichatbot.ml.MlIntegrationException.Kind.INVALID_CONFIGURATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MlClientConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withUserConfiguration(MlClientConfiguration.class);

    @ParameterizedTest
    @ValueSource(strings = {"local", "test"})
    void bindsPerProcessOverridesWithoutCallingConfiguredEndpointOnStartup(String profile) throws Exception {
        try (var listener = new ServerSocket()) {
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            listener.setSoTimeout(150);
            String origin = "http://127.0.0.1:" + listener.getLocalPort();
            runner.withPropertyValues("spring.profiles.active=" + profile, "ML_SERVICE_BASE_URL=" + origin,
                    "ML_CONNECT_TIMEOUT=250ms", "ML_READ_TIMEOUT=1500ms").run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(MlHttpClient.class);
                var settings = context.getBean(MlClientConfiguration.Settings.class);
                assertThat(settings.endpoint()).hasToString(origin + "/v1/analyze");
                assertThat(settings.connectTimeout()).isEqualTo(Duration.ofMillis(250));
                assertThat(settings.readTimeout()).isEqualTo(Duration.ofMillis(1500));
            });
            assertThatThrownBy(listener::accept).isInstanceOf(SocketTimeoutException.class);
        }
    }

    @Test
    void missingOriginLeavesStartupHealthyAndFailsOnlyWhenCalled() {
        runner.withPropertyValues("ML_SERVICE_BASE_URL=", "ML_CONNECT_TIMEOUT=200ms", "ML_READ_TIMEOUT=1200ms").run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(MlHttpClient.class);
            var settings = context.getBean(MlClientConfiguration.Settings.class);
            assertThat(settings.endpoint()).isNull();
            assertThat(settings.connectTimeout()).isEqualTo(Duration.ofMillis(200));
            assertThat(settings.readTimeout()).isEqualTo(Duration.ofMillis(1200));
            assertThatThrownBy(() -> context.getBean(MlHttpClient.class).analyze("fixture"))
                    .isInstanceOfSatisfying(MlIntegrationException.class,
                            failure -> assertThat(failure.kind()).isEqualTo(INVALID_CONFIGURATION));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///tmp/fixture", "/v1/analyze", "https://", "http://fixture.invalid:0",
            "http://fixture.invalid:65536", "https://fixture.invalid:", "https://fixture.invalid/v1",
            "https://fixture.invalid?opaque=fixture-segment", "https://fixture.invalid#fragment",
            "https://user:fixture-secret@fixture.invalid", "https://fixture invalid"})
    void rejectsUnsafeOrMalformedOriginsWithoutReportingRawUrl(String base) {
        runner.withPropertyValues("ML_SERVICE_BASE_URL=" + base).run(context -> {
            assertThat(context).hasFailed();
            var failure = context.getStartupFailure();
            assertThat(failure).hasRootCauseInstanceOf(MlIntegrationException.class)
                    .hasStackTraceContaining(INVALID_CONFIGURATION.name());
            var trace = new StringWriter();
            failure.printStackTrace(new PrintWriter(trace));
            assertThat(trace.toString()).doesNotContain(base);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"ML_CONNECT_TIMEOUT=0ms", "ML_READ_TIMEOUT=-5ms", "ML_READ_TIMEOUT=PT30000000000S"})
    void failsFastOnNonPositiveOrOverflowingTimeBudgets(String property) {
        runner.withPropertyValues("ML_SERVICE_BASE_URL=http://127.0.0.1:1", property).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(MlIntegrationException.class)
                    .hasStackTraceContaining(INVALID_CONFIGURATION.name());
        });
    }

    @Test
    void preservesTlsSchemeWithAnExplicitHttpsOrigin() {
        var settings = new MlClientConfiguration.Settings("https://fixture.invalid:9443/",
                Duration.ofMillis(200), Duration.ofMillis(1200));
        assertThat(settings.endpoint()).hasToString("https://fixture.invalid:9443/v1/analyze");
    }
}
