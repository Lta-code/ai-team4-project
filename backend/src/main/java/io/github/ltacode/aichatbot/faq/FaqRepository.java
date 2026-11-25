package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.intent.IntentCode;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FaqRepository extends JpaRepository<Faq, UUID> {
    Optional<Faq> findByIntentCodeAndSubtopicAndActiveTrue(IntentCode intentCode, String subtopic);
}
