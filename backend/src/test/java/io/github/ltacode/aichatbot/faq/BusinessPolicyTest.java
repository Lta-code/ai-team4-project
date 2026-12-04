package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.intent.IntentCode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BusinessPolicyTest {
    final FaqRepository repo=mock(FaqRepository.class);
    final PlatformTransactionManager tx=mock(PlatformTransactionManager.class);
    final FaqMatchingService service=new FaqMatchingService(repo,tx);
    @Test void exactActiveKeyAndUnchangedVerifiedAnswer() {
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(repo.findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode.OTHER,"COD")).thenReturn(List.of(new FaqRepository.MatchRow(UUID.randomUUID(),IntentCode.OTHER,"COD","Policy fixture, không phải policy Owner")));
        assertThat(service.businessPolicy(FaqMatchingService.BusinessTopic.COD).answer()).isEqualTo("Policy fixture, không phải policy Owner");
        verify(repo).findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode.OTHER,"COD");
    }
    @Test void missingConflictingAndUnusableNeverBecomeVerified() {
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var row=new FaqRepository.MatchRow(UUID.randomUUID(),IntentCode.OTHER,"COD","Fixture");
        when(repo.findTop2ByIntentCodeAndSubtopicAndActiveTrue(any(),anyString())).thenReturn(List.of(),List.of(row,row),List.of(new FaqRepository.MatchRow(row.id(),IntentCode.OTHER,"COD","")));
        assertThat(service.businessPolicy(FaqMatchingService.BusinessTopic.COD).outcome()).isEqualTo(FaqMatchResult.Outcome.FAQ_NOT_AVAILABLE);
        assertThat(service.businessPolicy(FaqMatchingService.BusinessTopic.COD).outcome()).isEqualTo(FaqMatchResult.Outcome.CATALOG_INCONSISTENCY);
        assertThat(service.businessPolicy(FaqMatchingService.BusinessTopic.COD).outcome()).isEqualTo(FaqMatchResult.Outcome.UNUSABLE_TEMPLATE);
    }
}
