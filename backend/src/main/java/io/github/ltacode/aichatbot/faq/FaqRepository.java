package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.intent.IntentCode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FaqRepository extends JpaRepository<Faq, UUID> {
    Optional<Faq> findByIntentCodeAndSubtopicAndActiveTrue(IntentCode intentCode, String subtopic);

    List<MatchRow> findTop2ByIntentCodeAndSubtopicAndActiveTrue(IntentCode intentCode, String subtopic);

    record MatchRow(UUID id, IntentCode intentCode, String subtopic, String answerTemplate) {
        @Override
        public String toString() {
            return "MatchRow[id=" + id + ", intentCode=" + intentCode + "]";
        }
    }
}
