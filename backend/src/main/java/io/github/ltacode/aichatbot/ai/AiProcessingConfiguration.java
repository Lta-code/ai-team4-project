package io.github.ltacode.aichatbot.ai;

import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.decision.BotReplyRenderer;
import io.github.ltacode.aichatbot.handoff.InternalHandoffService;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.prediction.IntentPredictionRepository;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.annotation.Validated;

@Configuration(proxyBeanMethods = false)
@Profile("(local | test) & !migration")
@ConditionalOnProperty(prefix = "chatbot.ai-processing", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AiProcessingConfiguration.Settings.class)
class AiProcessingConfiguration {
    @Bean(destroyMethod = "close")
    AiProcessingService aiProcessing(MessageRepository messages, IntentPredictionRepository predictions,
                                      MlHttpClient ml, PredictionPersistenceService persistence,
                                      ObjectProvider<AiDecisionProvider> decisions, Settings settings,
                                      BotReplyPersistence botReplies, InternalHandoffService handoffs) {
        return new AiProcessingService(messages, predictions, ml, persistence, decisions.getIfUnique(), settings,
                new BotReplyRenderer(), botReplies, handoffs);
    }

    @Validated
    @ConfigurationProperties("chatbot.ai-processing")
    record Settings(@DefaultValue("2") @Min(1) @Max(2) int workers,
                    @DefaultValue("16") @Min(1) @Max(16) int queueCapacity,
                    @DefaultValue("128") @Min(1) @Max(128) int terminalCapacity,
                    @DefaultValue("2") @Min(1) @Max(2) int maxAttempts,
                    @DefaultValue("100ms") Duration retryBackoff,
                    @DefaultValue("10s") Duration admissionBudget) {
        Settings {
            if (retryBackoff.isZero() || retryBackoff.isNegative()
                    || admissionBudget.compareTo(retryBackoff) <= 0
                    || admissionBudget.compareTo(Duration.ofSeconds(10)) > 0) {
                throw new IllegalArgumentException("AI processing requires 0 < retry backoff < budget <= 10s");
            }
        }
    }
}
