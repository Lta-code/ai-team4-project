package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.faq.FaqMatchResult.Evidence;
import io.github.ltacode.aichatbot.faq.FaqMatchResult.Outcome;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile("(local | test) & !migration")
public class FaqMatchingService {
    private static final Logger LOG = LoggerFactory.getLogger(FaqMatchingService.class);
    private static final Map<Intent, IntentCode> FAQ_INTENTS = Map.of(
            Intent.SHIPPING_INFO, IntentCode.SHIPPING_POLICY,
            Intent.RETURN_REFUND, IntentCode.RETURN_POLICY);

    private final FaqRepository faqs;
    private final TransactionTemplate reads;

    FaqMatchingService(FaqRepository faqs, PlatformTransactionManager transactions) {
        this.faqs = faqs;
        reads = new TransactionTemplate(transactions);
        reads.setReadOnly(true);
        reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        reads.setTimeout(5);
    }

    /** Additional exact FAQ keys; absent policy never inherits a different topic's answer. */
    public enum BusinessTopic {
        COD(IntentCode.OTHER, "COD"), PAYMENT_METHODS(IntentCode.OTHER, "PAYMENT_METHODS"),
        CONTACT_SUPPORT(IntentCode.OTHER, "CONTACT_SUPPORT"),
        INSPECTION_PERMISSION(IntentCode.RETURN_POLICY, "INSPECTION_PERMISSION"),
        FREE_SHIPPING(IntentCode.SHIPPING_POLICY, "FREE_SHIPPING");
        final IntentCode intent; final String key;
        BusinessTopic(IntentCode intent, String key) { this.intent=intent; this.key=key; }
    }
    public record BusinessPolicy(Outcome outcome, String answer) {
        @Override public String toString() { return "BusinessPolicy[outcome=" + outcome + "]"; }
    }
    public BusinessPolicy businessPolicy(BusinessTopic topic) {
        try {
            var rows = reads.execute(status -> faqs.findTop2ByIntentCodeAndSubtopicAndActiveTrue(topic.intent, topic.key));
            if (rows.isEmpty()) return new BusinessPolicy(Outcome.FAQ_NOT_AVAILABLE,null);
            if (rows.size()!=1 || rows.getFirst().id()==null || rows.getFirst().intentCode()!=topic.intent
                    || !topic.key.equals(rows.getFirst().subtopic())) return new BusinessPolicy(Outcome.CATALOG_INCONSISTENCY,null);
            String answer=rows.getFirst().answerTemplate();
            return Evidence.isUsableTemplate(answer) ? new BusinessPolicy(Outcome.MATCHED,answer)
                    : new BusinessPolicy(Outcome.UNUSABLE_TEMPLATE,null);
        } catch (DataAccessException | TransactionException failure) {
            LOG.warn("Business FAQ lookup failed outcome=DATABASE_FAILURE");
            return new BusinessPolicy(Outcome.DATABASE_FAILURE,null);
        }
    }

    public FaqMatchResult match(String customerText, Intent intent) {
        if (intent == null || !CustomerText.valid(customerText)) {
            return new FaqMatchResult(intent, null, List.of(), Outcome.INVALID_INPUT, null);
        }
        IntentCode mapped = FAQ_INTENTS.get(intent);
        String normalized = CustomerText.normalize(customerText);
        Outcome context = FaqPhraseRules.blockedContext(normalized);
        if (context != null) {
            return new FaqMatchResult(intent, mapped, List.of(), context, null);
        }
        if (mapped == null) {
            return new FaqMatchResult(intent, null, List.of(), Outcome.UNSUPPORTED_INTENT, null);
        }
        var resolution = FaqPhraseRules.resolve(mapped, normalized);
        if (resolution.blocked() != null) {
            return new FaqMatchResult(intent, mapped, resolution.candidates(), resolution.blocked(), null);
        }
        var topic = resolution.candidates().getFirst();
        try {
            var rows = reads.execute(status -> faqs.findTop2ByIntentCodeAndSubtopicAndActiveTrue(mapped, topic.name()));
            if (rows.isEmpty()) {
                return result(intent, mapped, topic, Outcome.FAQ_NOT_AVAILABLE, null);
            }
            if (rows.size() != 1 || !hasExpectedKey(rows.getFirst(), mapped, topic)) {
                LOG.warn("FAQ lookup failed outcome=CATALOG_INCONSISTENCY");
                return result(intent, mapped, topic, Outcome.CATALOG_INCONSISTENCY, null);
            }
            var row = rows.getFirst();
            if (!Evidence.isUsableTemplate(row.answerTemplate())) {
                return result(intent, mapped, topic, Outcome.UNUSABLE_TEMPLATE, null);
            }
            return result(intent, mapped, topic, Outcome.MATCHED,
                    new Evidence(row.id(), mapped, topic, row.answerTemplate()));
        } catch (DataAccessException | TransactionException failure) {
            LOG.warn("FAQ lookup failed outcome=DATABASE_FAILURE");
            return result(intent, mapped, topic, Outcome.DATABASE_FAILURE, null);
        }
    }

    private static FaqMatchResult result(Intent intent, IntentCode mapped, FaqSubtopic topic, Outcome outcome,
                                         Evidence evidence) {
        return new FaqMatchResult(intent, mapped, List.of(topic), outcome, evidence);
    }

    private static boolean hasExpectedKey(FaqRepository.MatchRow row, IntentCode mapped, FaqSubtopic topic) {
        return row != null && row.id() != null && row.intentCode() == mapped && topic.name().equals(row.subtopic());
    }

}
