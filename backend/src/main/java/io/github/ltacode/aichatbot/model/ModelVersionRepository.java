package io.github.ltacode.aichatbot.model;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModelVersionRepository extends JpaRepository<ModelVersion, UUID> {
    Optional<ModelVersion> findByActiveTrue();
    Optional<ModelVersion> findByVersion(String version);
}
