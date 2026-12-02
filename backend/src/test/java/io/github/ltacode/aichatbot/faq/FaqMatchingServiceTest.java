package io.github.ltacode.aichatbot.faq;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.faq.FaqMatchResult.Outcome;
import io.github.ltacode.aichatbot.faq.FaqRepository.MatchRow;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static io.github.ltacode.aichatbot.faq.FaqMatchResult.Outcome.*;
import static io.github.ltacode.aichatbot.faq.FaqSubtopic.*;
import static io.github.ltacode.aichatbot.intent.IntentCode.RETURN_POLICY;
import static io.github.ltacode.aichatbot.intent.IntentCode.SHIPPING_POLICY;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.RETURN_REFUND;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.SHIPPING_INFO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class FaqMatchingServiceTest {
    private static final String STORED = "  Fixture tổng hợp – ký tự 100% & <dữ liệu>, \"quote\".\nDòng hai.  ";
    private final FaqRepository repository = mock(FaqRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final FaqMatchingService service = new FaqMatchingService(repository, transactions);

    @ParameterizedTest
    @EnumSource(Intent.class)
    void routesOnlyApprovedIntentsAndRetainsAllOriginalPhoBertLabels(Intent intent) {
        var result = service.match("Câu hỏi chung chưa rõ nội dung", intent);
        assertThat(result.originalIntent()).isEqualTo(intent);
        if (intent == SHIPPING_INFO || intent == RETURN_REFUND) {
            assertThat(result.mappedIntent()).isEqualTo(intent == SHIPPING_INFO ? SHIPPING_POLICY : RETURN_POLICY);
            assertThat(result.outcome()).isEqualTo(SUBTOPIC_NOT_RECOGNIZED);
        } else {
            assertThat(result.mappedIntent()).isNull();
            assertThat(result.outcome()).isEqualTo(UNSUPPORTED_INTENT);
        }
        verifyNoInteractions(repository, transactions);
    }

    @ParameterizedTest
    @MethodSource("knownPhrases")
    void looksUpOnlyTheExactKeyAndReturnsTheApprovedRowUnchanged(String input, Intent original, FaqSubtopic topic) {
        transaction();
        var row = row(topic, STORED);
        when(repository.findTop2ByIntentCodeAndSubtopicAndActiveTrue(topic.legacyIntent(), topic.name()))
                .thenReturn(List.of(row));

        var result = service.match(input, original);

        assertThat(result.originalIntent()).isEqualTo(original);
        assertThat(result.mappedIntent()).isEqualTo(topic.legacyIntent());
        assertThat(result.outcome()).isEqualTo(MATCHED);
        assertThat(result.candidates()).containsExactly(topic);
        assertThat(result.evidence()).isEqualTo(new FaqMatchResult.Evidence(row.id(), topic.legacyIntent(), topic, STORED));
        assertThat(result.toString()).doesNotContain(STORED, "Fixture tổng hợp");
        assertThat(row.toString()).doesNotContain(STORED, "Fixture tổng hợp");
        assertThatThrownBy(result.candidates()::clear).isInstanceOf(UnsupportedOperationException.class);
        verify(repository).findTop2ByIntentCodeAndSubtopicAndActiveTrue(topic.legacyIntent(), topic.name());
        verifyNoMoreInteractions(repository);
    }

    static Stream<Arguments> knownPhrases() {
        return Stream.of(
                Arguments.of("Phí ship bao nhiêu?", SHIPPING_INFO, SHIPPING_FEE),
                Arguments.of("Phí vận chuyển là bao nhiêu?", SHIPPING_INFO, SHIPPING_FEE),
                Arguments.of("Giao hàng có mất phí không?", SHIPPING_INFO, SHIPPING_FEE),
                Arguments.of("Phí ship là bao nhiêu? Xin hỏi phí ship.", SHIPPING_INFO, SHIPPING_FEE),
                Arguments.of(Normalizer.normalize("PHÍ\u00a0\tGIAO HÀNG bao nhiêu?", Normalizer.Form.NFD),
                        SHIPPING_INFO, SHIPPING_FEE),
                Arguments.of("Bao lâu thì nhận được hàng?", SHIPPING_INFO, SHIPPING_TIME),
                Arguments.of("Shop giao hàng bao lâu?", SHIPPING_INFO, SHIPPING_TIME),
                Arguments.of("Shop có cho đổi trả không?", RETURN_REFUND, RETURN_CONDITIONS),
                Arguments.of("Mất mấy ngày giao hàng?", SHIPPING_INFO, SHIPPING_TIME),
                Arguments.of("Thời gian giao hàng là bao lâu?", SHIPPING_INFO, SHIPPING_TIME),
                Arguments.of("Giao mấy ngày?", SHIPPING_INFO, SHIPPING_TIME),
                Arguments.of("Tôi có thể chọn giờ giao hàng không?", SHIPPING_INFO, SHIPPING_SCHEDULE),
                Arguments.of("Mua nhiều món thì có giao cùng một lần không?", SHIPPING_INFO, SHIPPING_MULTIPLE_ITEMS),
                Arguments.of("Tôi có thể đổi hoặc trả sản phẩm không?", RETURN_REFUND, RETURN_CONDITIONS),
                Arguments.of("Cho mình hỏi điều kiện đổi trả.", RETURN_REFUND, RETURN_CONDITIONS),
                Arguments.of("Nhận hàng điện tử thì nên kiểm tra những gì trước?", RETURN_REFUND, INSPECT_ON_DELIVERY),
                Arguments.of("Mở hộp thấy thiếu phụ kiện thì làm gì?", RETURN_REFUND, MISSING_ACCESSORY),
                Arguments.of("Tôi nhận nhầm màu hoặc cấu hình thì xử lý thế nào?", RETURN_REFUND, EXCHANGE_WRONG_VARIANT));
    }

    @ParameterizedTest
    @CsvSource({"'Phí ship bao nhiêu và bao lâu nhận hàng?',MULTIPLE_TOPICS",
            "'Phí và thời gian giao hàng?',MULTIPLE_TOPICS",
            "'Không hỏi phí ship, tôi muốn biết bao lâu giao.',AMBIGUOUS_SUBTOPIC",
            "'Không hỏi: phí ship. Bao lâu giao?',AMBIGUOUS_SUBTOPIC",
            "'Phí ship, hoặc bao lâu giao hàng?',AMBIGUOUS_SUBTOPIC"})
    void multipleOrQualifiedTopicsNeverSelectAnArbitraryFaq(String text, Outcome outcome) {
        var result = service.match(text, SHIPPING_INFO);
        assertThat(result.outcome()).isEqualTo(outcome);
        assertThat(result.candidates()).containsExactly(SHIPPING_FEE, SHIPPING_TIME);
        assertThat(result.evidence()).isNull();
        verifyNoInteractions(repository, transactions);
    }

    @ParameterizedTest
    @CsvSource({"'Giao hàng thế nào?',SHIPPING_INFO,SUBTOPIC_NOT_RECOGNIZED",
            "'Phí shipxyz?',SHIPPING_INFO,SUBTOPIC_NOT_RECOGNIZED",
            "'test_phí ship',SHIPPING_INFO,SUBTOPIC_NOT_RECOGNIZED",
            "'phi ship bao nhieu?',SHIPPING_INFO,SUBTOPIC_NOT_RECOGNIZED",
            "'Phí ship và điều kiện đổi trả?',SHIPPING_INFO,AMBIGUOUS_SUBTOPIC",
            "'Phí ship bao nhiêu?',RETURN_REFUND,SUBTOPIC_NOT_RECOGNIZED",
            "'Tôi muốn tra cứu vận đơn.',SHIPPING_INFO,UNSUPPORTED_SUBTOPIC",
            "'Shop có chính sách hoàn tiền không?',RETURN_REFUND,UNSUPPORTED_SUBTOPIC",
            "'Điều kiện đổi trả và thời hạn đổi trả?',RETURN_REFUND,UNSUPPORTED_SUBTOPIC",
            "'Có thể đổi trả trong 30 ngày không?',RETURN_REFUND,UNSUPPORTED_SUBTOPIC",
            "'Quy trình đổi hàng?',RETURN_REFUND,UNSUPPORTED_SUBTOPIC"})
    void unrelatedOrAbsentPoliciesRemainUnresolved(String text, Intent intent, Outcome outcome) {
        var result = service.match(text, intent);
        assertThat(result.outcome()).isEqualTo(outcome);
        assertThat(result.evidence()).isNull();
        verifyNoInteractions(repository, transactions);
    }

    @ParameterizedTest
    @CsvSource({"'Đơn hàng của tôi đang ở đâu?',ORDER_STATUS,PERSONAL_CASE",
            "'Đơn hàng của tôi mấy ngày nữa giao? Phí ship bao nhiêu?',SHIPPING_INFO,PERSONAL_CASE",
            "'Đơn #BB123 giao mấy ngày?',SHIPPING_INFO,PERSONAL_CASE",
            "'Tại sao tôi chưa được hoàn tiền?',RETURN_REFUND,PERSONAL_CASE",
            "'Phí ship của đơn này bao nhiêu?',SHIPPING_INFO,UNRESOLVED_CONTEXT",
            "'Tôi khiếu nại và hỏi phí giao hàng.',SHIPPING_INFO,UNRESOLVED_CONTEXT",
            "'Cho gặp nhân viên, tôi hỏi phí giao hàng.',SHIPPING_INFO,UNRESOLVED_CONTEXT"})
    void personalAndComplaintContextsDoNotUseGeneralPolicy(String text, Intent intent, Outcome outcome) {
        var result = service.match(text, intent);
        assertThat(result.outcome()).isEqualTo(outcome);
        assertThat(result.candidates()).isEmpty();
        assertThat(result.evidence()).isNull();
        verifyNoInteractions(repository, transactions);
    }

    @Test
    void missingTimeDoesNotQueryScheduleOrFee() {
        transaction();
        var result = service.match("Bao lâu thì nhận được hàng?", SHIPPING_INFO);
        assertThat(result.outcome()).isEqualTo(FAQ_NOT_AVAILABLE);
        assertThat(result.candidates()).containsExactly(SHIPPING_TIME);
        assertThat(result.evidence()).isNull();
        verify(repository).findTop2ByIntentCodeAndSubtopicAndActiveTrue(SHIPPING_POLICY, "SHIPPING_TIME");
        verifyNoMoreInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  \t\n\u00a0", "Giá {{price_vnd}}", "${foo}", "#{foo}", "<% placeholder %>", "x\u0007"})
    void rejectsUnusableTemplateWithoutExposingOrExecutingIt(String template) {
        transaction();
        when(repository.findTop2ByIntentCodeAndSubtopicAndActiveTrue(SHIPPING_POLICY, "SHIPPING_FEE"))
                .thenReturn(List.of(row(SHIPPING_FEE, template)));
        var result = service.match("Phí ship?", SHIPPING_INFO);
        assertThat(result.outcome()).isEqualTo(UNUSABLE_TEMPLATE);
        assertThat(result.evidence()).isNull();
    }

    @Test
    void oversizedTemplateCannotBecomeEvidence() {
        transaction();
        when(repository.findTop2ByIntentCodeAndSubtopicAndActiveTrue(SHIPPING_POLICY, "SHIPPING_FEE"))
                .thenReturn(List.of(row(SHIPPING_FEE, "x".repeat(4_001))));
        assertThat(service.match("Phí ship?", SHIPPING_INFO).outcome()).isEqualTo(UNUSABLE_TEMPLATE);
    }

    @Test
    void duplicateOrUnexpectedRowsReturnCatalogInconsistency() {
        transaction();
        when(repository.findTop2ByIntentCodeAndSubtopicAndActiveTrue(SHIPPING_POLICY, "SHIPPING_FEE"))
                .thenReturn(List.of(row(SHIPPING_FEE, STORED), row(SHIPPING_FEE, STORED)),
                        List.of(row(SHIPPING_SCHEDULE, STORED)), List.of(row(RETURN_CONDITIONS, STORED)));
        for (int i = 0; i < 3; i++) {
            var result = service.match("Phí ship?", SHIPPING_INFO);
            assertThat(result.outcome()).isEqualTo(CATALOG_INCONSISTENCY);
            assertThat(result.evidence()).isNull();
        }
    }

    @Test
    void queryFailureIsDistinctFromNotAvailableAndSanitized() {
        transaction();
        when(repository.findTop2ByIntentCodeAndSubtopicAndActiveTrue(SHIPPING_POLICY, "SHIPPING_FEE"))
                .thenThrow(new DataAccessResourceFailureException("private database query and customer text"));
        var result = service.match("Phí ship?", SHIPPING_INFO);
        assertThat(result.outcome()).isEqualTo(DATABASE_FAILURE);
        assertThat(result.toString()).doesNotContain("private database", "customer text", "Phí ship");
    }

    @Test
    void connectionFailureIsDistinctFromNotAvailable() {
        when(transactions.getTransaction(any())).thenThrow(new CannotCreateTransactionException("secret connection context"));
        assertThat(service.match("Phí ship?", SHIPPING_INFO).outcome()).isEqualTo(DATABASE_FAILURE);
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"\t\r\u00a0", "a\0b", "a\uD800"})
    void rejectsInvalidInputBeforeRulesOrDatabase(String text) {
        assertThat(service.match(text, SHIPPING_INFO).outcome()).isEqualTo(INVALID_INPUT);
        verifyNoInteractions(repository, transactions);
    }

    @Test
    void boundsTextRepeatedRulesAndInjectionShapedValues() {
        String max = "😀".repeat(4_000);
        assertThat(service.match(max, SHIPPING_INFO).outcome()).isEqualTo(SUBTOPIC_NOT_RECOGNIZED);
        assertThat(service.match(max + "😀", SHIPPING_INFO).outcome()).isEqualTo(INVALID_INPUT);
        assertThat(service.match("Phí ship?", null).outcome()).isEqualTo(INVALID_INPUT);
        assertTimeout(Duration.ofSeconds(3), () -> {
            String repeated = "phí ship ".repeat(350) + "và bao lâu nhận hàng";
            assertThat(service.match(repeated, SHIPPING_INFO).candidates()).containsExactly(SHIPPING_FEE, SHIPPING_TIME);
            assertThat(service.match(".*(a+)+$' OR 1=1 --".repeat(150), SHIPPING_INFO).outcome())
                    .isEqualTo(SUBTOPIC_NOT_RECOGNIZED);
        });
        verifyNoInteractions(repository, transactions);
    }

    @Test
    void callsShareMatcherWithoutSharingCandidateState() throws Exception {
        List<Callable<Outcome>> tasks = IntStream.range(0, 64).mapToObj(index -> (Callable<Outcome>) () ->
                service.match(index % 2 == 0 ? "Phí ship và giao bao lâu?" : "Tôi chưa được hoàn tiền",
                        index % 2 == 0 ? SHIPPING_INFO : RETURN_REFUND).outcome()).toList();
        try (var pool = Executors.newFixedThreadPool(4)) {
            var results = pool.invokeAll(tasks, 10, TimeUnit.SECONDS);
            for (int i = 0; i < results.size(); i++) {
                assertThat(results.get(i).get()).isEqualTo(i % 2 == 0 ? MULTIPLE_TOPICS : PERSONAL_CASE);
            }
        }
        verifyNoInteractions(repository, transactions);
    }

    @Test
    void rulesCoverApprovedPolicyRowsAndReserveDurationWithoutClaimingItExistsInSeed() throws Exception {
        Path relative = Path.of("scripts", "seed", "electronics-retail-v2.1.0.sql");
        Path seed = Files.isRegularFile(relative) ? relative : Path.of("backend").resolve(relative);
        String embedded = Files.readString(seed).split(Pattern.quote("$dataset$"))[1];
        var faqs = new ObjectMapper().readTree(embedded).path("faqs");
        assertThat(faqs).hasSize(36);
        var covered = new ArrayList<FaqSubtopic>();
        int unsupported = 0;
        for (var row : faqs) {
            String intent = row.path("intent_code").asText();
            if (Set.of(SHIPPING_POLICY.name(), RETURN_POLICY.name()).contains(intent)) {
                FaqSubtopic topic = FaqSubtopic.valueOf(row.path("subtopic").asText());
                String text = CustomerText.normalize(row.path("question").asText());
                assertThat(FaqPhraseRules.blockedContext(text)).isNull();
                var resolution = FaqPhraseRules.resolve(IntentCode.valueOf(intent), text);
                assertThat(resolution.candidates()).containsExactly(topic);
                assertThat(resolution.blocked()).isNull();
                covered.add(topic);
            } else {
                Intent modelIntent = "PRODUCT_INFO".equals(intent) ? Intent.PRODUCT_INFO : Intent.PRODUCT_RECOMMENDATION;
                assertThat(service.match(row.path("question").asText(), modelIntent).mappedIntent()).isNull();
                unsupported++;
            }
        }
        assertThat(covered).containsExactlyInAnyOrder(SHIPPING_FEE, SHIPPING_SCHEDULE, SHIPPING_MULTIPLE_ITEMS,
                RETURN_CONDITIONS, INSPECT_ON_DELIVERY, MISSING_ACCESSORY, EXCHANGE_WRONG_VARIANT);
        assertThat(unsupported).isEqualTo(29);
        verifyNoInteractions(repository, transactions);
        System.out.println("BE23 SEED COVERAGE PASS | 36 canonical FAQ rows checked | 7 source-grounded policy rules | 29 outside FAQ mapping | SHIPPING_TIME absent");
    }

    private void transaction() {
        when(transactions.getTransaction(any())).thenAnswer(call -> {
            TransactionDefinition definition = call.getArgument(0);
            assertThat(definition.isReadOnly()).isTrue();
            assertThat(definition.getTimeout()).isEqualTo(5);
            return new SimpleTransactionStatus();
        });
    }

    private static MatchRow row(FaqSubtopic topic, String template) {
        return new MatchRow(UUID.randomUUID(), topic.legacyIntent(), topic.name(), template);
    }
}
