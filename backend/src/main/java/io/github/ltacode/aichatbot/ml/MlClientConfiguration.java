package io.github.ltacode.aichatbot.ml;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static io.github.ltacode.aichatbot.ml.MlIntegrationException.Kind.INVALID_CONFIGURATION;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MlClientConfiguration.Settings.class)
class MlClientConfiguration {
    @Bean
    MlHttpClient mlHttpClient(Settings settings, ObjectMapper mapper) {
        return new MlHttpClient(settings, mapper);
    }

    @ConfigurationProperties("chatbot.ml")
    record Settings(String baseUrl, @DefaultValue("200ms") Duration connectTimeout,
                    @DefaultValue("1200ms") Duration readTimeout) {
        URI endpoint() {
            validateTimeout(connectTimeout);
            validateTimeout(readTimeout);
            if (baseUrl == null || baseUrl.isBlank()) {
                return null;
            }
            try {
                URI base = new URI(baseUrl);
                if (!("http".equalsIgnoreCase(base.getScheme()) || "https".equalsIgnoreCase(base.getScheme()))
                        || base.getHost() == null || base.getRawAuthority().endsWith(":")
                        || base.getPort() == 0 || base.getPort() > 65535
                        || base.getRawUserInfo() != null || base.getRawQuery() != null || base.getRawFragment() != null
                        || !("".equals(base.getRawPath()) || "/".equals(base.getRawPath()))) {
                    throw new MlIntegrationException(INVALID_CONFIGURATION, null);
                }
                return base.resolve("/v1/analyze");
            } catch (URISyntaxException failure) {
                throw new MlIntegrationException(INVALID_CONFIGURATION, null);
            }
        }

        private static void validateTimeout(Duration timeout) {
            if (timeout == null || timeout.isZero() || timeout.isNegative() || timeout.compareTo(Duration.ofNanos(Long.MAX_VALUE)) > 0) {
                throw new MlIntegrationException(INVALID_CONFIGURATION, null);
            }
        }

        @Override public String toString() { return "MlClientConfiguration.Settings[redacted]"; }
    }
}
