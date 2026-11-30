package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.decision.DecisionResult.FaqEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact;
import io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode;
import io.github.ltacode.aichatbot.faq.FaqMatchResult;
import io.github.ltacode.aichatbot.faq.FaqMatchingService;
import io.github.ltacode.aichatbot.faq.FaqRepository;
import io.github.ltacode.aichatbot.faq.FaqSubtopic;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.handoff.InternalHandoffService;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.prediction.IntentPredictionRepository;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceService;
import io.github.ltacode.aichatbot.product.ProductLookupService;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static io.github.ltacode.aichatbot.decision.DecisionEngineTest.analysis;
import static io.github.ltacode.aichatbot.decision.DecisionEngineTest.assertDecision;
import static io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode.*;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class DecisionProviderCompositionTest {
    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final FaqRepository faqs = mock(FaqRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);

    @Test
    void actualYamlRegistersBusinessProviderWithoutActivatingProcessing() {
        configured().run(context -> {
            assertThat(context).hasSingleBean(AiDecisionProvider.class).doesNotHaveBean(workerType("AiProcessingService"));
            var provider = context.getBean(AiDecisionProvider.class);
            assertThat(provider).isInstanceOf(BusinessAiDecisionProvider.class);
            assertDecision(provider.decide("Xin chào", analysis(GREETING, "0.79999")), CLARIFY, LOW_CONFIDENCE);
            assertDecision(provider.decide("Xin chào", analysis(GREETING, "0.8")), AUTO_REPLY, APPROVED_GREETING);
            verifyNoInteractions(jdbc, faqs, transactions);
        });
    }

    @Test
    void primarySyntheticProviderIsUnambiguousWhenProcessingIsExplicitlyEnabledInTest() {
        configured().withUserConfiguration(FixtureProvider.class)
                .withPropertyValues("chatbot.ai-processing.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(workerType("AiProcessingService"));
                    assertThat(context.getBeansOfType(AiDecisionProvider.class)).hasSize(2);
                    assertThat(context.getBeanProvider(AiDecisionProvider.class).getIfUnique())
                            .isSameAs(context.getBean("syntheticDecisionProvider"));
                    verifyNoInteractions(jdbc, faqs, transactions);
                });
    }

    @Test
    void validExternalThresholdOverridesDemoDefault() {
        configured().withPropertyValues("AI_CONFIDENCE_THRESHOLD=0.90").run(context -> {
            var provider = context.getBean(AiDecisionProvider.class);
            assertDecision(provider.decide("Xin chào", analysis(GREETING, "0.8")), CLARIFY, LOW_CONFIDENCE);
            assertDecision(provider.decide("Xin chào", analysis(GREETING, "0.90")), AUTO_REPLY, APPROVED_GREETING);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "NaN", "-0.01", "0", "1.01"})
    void malformedOrOutOfRangeConfiguredThresholdFailsBeforeActivation(String configured) {
        configured().withPropertyValues("AI_CONFIDENCE_THRESHOLD=" + configured)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void missingFinalConfigurationValueFailsRatherThanSilentlyAllowingReplies() {
        base().run(context -> assertThat(context).hasFailed());
    }

    @Test
    void humanOverrideAndLowConfidenceNeverLoadFacts() {
        configured().run(context -> {
            var provider = context.getBean(AiDecisionProvider.class);
            assertDecision(provider.decide("Cho tôi gặp nhân viên.", analysis(GREETING, "0.99")),
                    HANDOFF, HUMAN_SUPPORT_REQUESTED);
            assertDecision(provider.decide("Phí ship bao nhiêu?", analysis(SHIPPING_INFO, "0.79999")),
                    CLARIFY, LOW_CONFIDENCE);
            verifyNoInteractions(jdbc, faqs, transactions);
            System.out.println("BE24 OVERRIDE PASS | high-confidence greeting yields HANDOFF | low score and safety skip reads");
        });
    }

    @Test
    void highConfidenceDoesNotReplaceAMissingProductReference() {
        configured().run(context -> {
            var provider = context.getBean(AiDecisionProvider.class);

            var result = provider.decide("Cho hỏi giá bao nhiêu?", analysis(PRODUCT_INFO, "0.99"));

            assertDecision(result, CLARIFY, MISSING_REQUIRED_SLOT);
            verifyNoInteractions(jdbc, faqs, transactions);
        });
    }

    @Test
    void humanOverrideBypassesAnOtherwiseAnswerableFaq() {
        var productLookup = mock(ProductLookupService.class);
        var faqMatcher = mock(FaqMatchingService.class);
        var engine = new DecisionEngine(new DecisionThreshold(new BigDecimal("0.80")));
        var provider = new BusinessAiDecisionProvider(engine, productLookup, faqMatcher);
        var subtopic = FaqSubtopic.SHIPPING_FEE;
        var evidence = new FaqMatchResult.Evidence(
                UUID.fromString("00000001-1111-4111-8111-000000000001"),
                IntentCode.SHIPPING_POLICY, subtopic, "Phí giao hàng được xác nhận khi tư vấn.");
        when(faqMatcher.match(anyString(), eq(SHIPPING_INFO))).thenReturn(new FaqMatchResult(
                SHIPPING_INFO, IntentCode.SHIPPING_POLICY, List.of(subtopic), FaqMatchResult.Outcome.MATCHED, evidence));
        String question = "Phí ship bao nhiêu?";
        var highConfidence = analysis(SHIPPING_INFO, "0.99");

        var answerable = provider.decide(question, highConfidence);
        var override = provider.decide(question + " Cho tôi gặp nhân viên.", highConfidence);

        assertDecision(answerable, AUTO_REPLY, VERIFIED_FAQ_TEMPLATE);
        assertDecision(override, HANDOFF, HUMAN_SUPPORT_REQUESTED);
        assertThat(override.evidence()).isNull();
        verify(faqMatcher).match(question, SHIPPING_INFO);
        verifyNoMoreInteractions(faqMatcher);
        verifyNoInteractions(productLookup);
    }

    @Test
    void lowConfidenceBypassesCatalogEvenWithARecognizedSku() {
        var productLookup = mock(ProductLookupService.class);
        var faqMatcher = mock(FaqMatchingService.class);
        var engine = new DecisionEngine(new DecisionThreshold(new BigDecimal("0.80")));
        var provider = new BusinessAiDecisionProvider(engine, productLookup, faqMatcher);

        var result = provider.decide("RT-LT-001 giá bao nhiêu?", analysis(PRODUCT_INFO, "0.79999"));

        assertDecision(result, CLARIFY, LOW_CONFIDENCE);
        assertThat(result.evidence()).isNull();
        verifyNoInteractions(productLookup, faqMatcher);
    }

    @Test
    void headphonePreservesActualBe21AndBe22RejectionBeforeAnyQuery() {
        configured().run(context -> {
            var provider = context.getBean(AiDecisionProvider.class);
            var result = provider.decide("tai nghe Bluetooth dưới 300k", analysis(PRODUCT_RECOMMENDATION, "0.99",
                    new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "tai nghe")));
            assertDecision(result, HANDOFF, UNSUPPORTED_CRITERIA);
            var evidence = (ProductEvidence) result.evidence();
            assertThat(evidence.lookup().issues()).contains(Issue.UNKNOWN_CATEGORY);
            assertThat(evidence.lookup().unresolved()).contains(new RequestedCriterion(Criterion.CATEGORY, "tai nghe"));
            assertThat(evidence.lookup().products()).isEmpty();
            verifyNoInteractions(jdbc, faqs, transactions);
            System.out.println("BE24 HEADPHONE PASS | real BE21/BE22 | unsupported criteria retained | HANDOFF before query");
        });
    }

    @Test
    void actualFaqMatcherDoesNotSubstituteForUnavailableShippingTime() {
        readTransaction();
        when(faqs.findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "SHIPPING_FEE"))
                .thenReturn(List.of(new FaqRepository.MatchRow(UUID.randomUUID(), IntentCode.SHIPPING_POLICY,
                        "SHIPPING_FEE", "  Static synthetic fee fixture.  ")));
        when(faqs.findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "SHIPPING_TIME"))
                .thenReturn(List.of(), List.of(new FaqRepository.MatchRow(UUID.randomUUID(), IntentCode.SHIPPING_POLICY,
                        "SHIPPING_TIME", "[Synthetic duration evidence for composition only]")));
        configured().run(context -> {
            var provider = context.getBean(AiDecisionProvider.class);
            var missing = provider.decide("Bao lâu thì nhận được hàng?", analysis(SHIPPING_INFO, "0.99"));
            assertDecision(missing, HANDOFF, FAQ_NOT_AVAILABLE);
            assertThat(((FaqEvidence) missing.evidence()).match().candidates()).containsExactly(FaqSubtopic.SHIPPING_TIME);
            verify(faqs).findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "SHIPPING_TIME");
            verifyNoMoreInteractions(faqs);

            assertDecision(provider.decide("Phí ship bao nhiêu?", analysis(SHIPPING_INFO, "0.79999")), CLARIFY, LOW_CONFIDENCE);
            verifyNoMoreInteractions(faqs);
            var valid = provider.decide("Phí ship bao nhiêu?", analysis(SHIPPING_INFO, "0.8"));
            assertDecision(valid, AUTO_REPLY, VERIFIED_FAQ_TEMPLATE);
            assertThat(((FaqEvidence) valid.evidence()).match().evidence().answerTemplate())
                    .isEqualTo("  Static synthetic fee fixture.  ");
            verify(faqs).findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "SHIPPING_FEE");

            var syntheticTime = provider.decide("Bao lâu thì nhận được hàng?", analysis(SHIPPING_INFO, "0.99"));
            assertDecision(syntheticTime, AUTO_REPLY, VERIFIED_FAQ_TEMPLATE);
            assertThat(((FaqEvidence) syntheticTime.evidence()).match().evidence().subtopic())
                    .isEqualTo(FaqSubtopic.SHIPPING_TIME);
            verify(faqs, times(2)).findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "SHIPPING_TIME");
            verifyNoMoreInteractions(faqs);
            verifyNoInteractions(jdbc);
            System.out.println("BE24 FAQ PASS | missing shipping time yields HANDOFF | exact fee/time fixtures use their own keys | low score skips retrieval");
        });
    }

    @ParameterizedTest
    @CsvSource({"'RT-LT-001 giá bao nhiêu?',250000.00,,AUTO_REPLY,VERIFIED_PRODUCT_FACTS,PRICE",
            "'RT-LT-001 giá bao nhiêu?',,,HANDOFF,REQUIRED_PRICE_UNKNOWN,PRICE",
            "'RT-LT-001 còn hàng không?',,,HANDOFF,REQUIRED_STOCK_UNKNOWN,STOCK",
            "'RT-LT-001 còn hàng không?',,0,AUTO_REPLY,VERIFIED_PRODUCT_FACTS,STOCK",
            "'RT-LT-001 RAM bao nhiêu?',,,AUTO_REPLY,VERIFIED_PRODUCT_FACTS,RAM_GB",
            "'RT-LT-001 bộ nhớ trong là bao nhiêu?',,,HANDOFF,REQUIRED_ATTRIBUTE_UNKNOWN,STORAGE_GB",
            "'RT-LT-001 CPU là gì?',,,HANDOFF,UNSUPPORTED_CRITERIA,UNSUPPORTED_SPECIFICATION"})
    void exactProductFactsAreCheckedThroughTheActualLookup(String text, String price, Integer stock,
                                                           io.github.ltacode.aichatbot.prediction.PredictionDecision action,
                                                           ReasonCode reason, ProductFact requested) throws SQLException {
        readTransaction();
        stubProductRow(price, stock);
        configured().run(context -> {
            var provider = context.getBean(AiDecisionProvider.class);
            var result = provider.decide(text, analysis(PRODUCT_INFO, "0.90"));
            assertDecision(result, action, reason);
            var evidence = (ProductEvidence) result.evidence();
            assertThat(evidence.requestedFacts()).containsExactly(requested);
            assertThat(evidence.lookup().products()).hasSize(1);
            if (action == HANDOFF) {
                assertThat(evidence.missingFacts()).containsExactly(requested);
            }
            verify(jdbc).sql(argThat(sql -> sql.contains("p.is_active IS TRUE") && sql.contains("p.sku = :sku")));
            verifyNoInteractions(faqs);
        });
    }

    @Test
    void unresolvedMemoryFilterIsStillBlockedBySlotAndProductServices() {
        configured().run(context -> {
            var provider = context.getBean(AiDecisionProvider.class);
            var result = provider.decide("laptop RAM nhanh", analysis(PRODUCT_RECOMMENDATION, "0.99"));
            assertDecision(result, HANDOFF, UNSUPPORTED_CRITERIA);
            assertThat(((ProductEvidence) result.evidence()).lookup().issues()).contains(Issue.ATTRIBUTE_NOT_SUPPORTED);
            verifyNoInteractions(jdbc, faqs, transactions);
        });
    }

    private ApplicationContextRunner configured() {
        return base().withInitializer(new ConfigDataApplicationContextInitializer());
    }

    private ApplicationContextRunner base() {
        return new ApplicationContextRunner().withInitializer(context -> {
                    context.getEnvironment().setActiveProfiles("test");
                    context.getBeanFactory().registerSingleton("predictionPersistence", mock(PredictionPersistenceService.class));
                    context.getBeanFactory().registerSingleton("botReplyPersistence", mock(BotReplyPersistence.class));
                    context.getBeanFactory().registerSingleton("internalHandoffService", mock(InternalHandoffService.class));
                }).withUserConfiguration(DecisionProviderConfiguration.class, CatalogWiring.class,
                        workerType("AiProcessingConfiguration"))
                .withBean(JdbcClient.class, () -> jdbc)
                .withBean(FaqRepository.class, () -> faqs)
                .withBean(PlatformTransactionManager.class, () -> transactions)
                .withBean(MessageRepository.class, () -> mock(MessageRepository.class))
                .withBean(IntentPredictionRepository.class, () -> mock(IntentPredictionRepository.class))
                .withBean(MlHttpClient.class, () -> mock(MlHttpClient.class));
    }

    private void readTransaction() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void stubProductRow(String price, Integer stock) throws SQLException {
        var statement = mock(JdbcClient.StatementSpec.class);
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.params(anyMap())).thenReturn(statement);
        var row = mock(ResultSet.class);
        when(row.getObject("id", UUID.class)).thenReturn(UUID.randomUUID());
        when(row.getString("sku")).thenReturn("RT-LT-001");
        when(row.getString("name")).thenReturn("Synthetic Laptop");
        when(row.getString("category")).thenReturn("laptop");
        when(row.getBigDecimal("price")).thenReturn(price == null ? null : new BigDecimal(price));
        when(row.getObject("stock_qty", Integer.class)).thenReturn(stock);
        when(row.getBigDecimal("ram_gb")).thenReturn(new BigDecimal("16"));
        when(statement.query(any(RowMapper.class))).thenAnswer(invocation -> {
            RowMapper<Object> mapper = invocation.getArgument(0);
            Object mapped = mapper.mapRow(row, 0);
            var result = mock(JdbcClient.MappedQuerySpec.class);
            when(result.list()).thenReturn(List.of(mapped));
            return result;
        });
    }

    private static Class<?> workerType(String name) {
        try {
            return Class.forName("io.github.ltacode.aichatbot.ai." + name);
        } catch (ClassNotFoundException failure) {
            throw new AssertionError(failure);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackageClasses = ProductLookupService.class,
            excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                    pattern = "io\\.github\\.ltacode\\.aichatbot\\.product\\.AdminProduct.*"))
    @Import(FaqMatchingService.class)
    static class CatalogWiring { }

    @Configuration(proxyBeanMethods = false)
    static class FixtureProvider {
        @Bean
        @Primary
        AiDecisionProvider syntheticDecisionProvider() {
            return (customerText, analysis) -> new DecisionResult(CLARIFY, MODEL_FALLBACK, analysis.intent(), null);
        }
    }
}
