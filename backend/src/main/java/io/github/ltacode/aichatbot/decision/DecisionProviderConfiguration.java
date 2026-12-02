package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.faq.FaqMatchingService;
import io.github.ltacode.aichatbot.product.ProductLookupService;
import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("(local | test) & !migration")
class DecisionProviderConfiguration {
    @Bean
    AiDecisionProvider businessAiDecisionProvider(@Value("${chatbot.decision.confidence-threshold}") String configured,
                                                   ProductLookupService products, FaqMatchingService faqs,
                                                   @Value("${chatbot.decision.fashion-only:false}") boolean fashionOnly) {
        try {
            var threshold = new DecisionThreshold(new BigDecimal(configured));
            return new BusinessAiDecisionProvider(new DecisionEngine(threshold), products, faqs, fashionOnly);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("AI confidence threshold must be a decimal in (0,1]");
        }
    }
}
