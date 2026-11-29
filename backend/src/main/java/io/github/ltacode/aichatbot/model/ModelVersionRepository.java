package io.github.ltacode.aichatbot.model;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ModelVersionRepository extends JpaRepository<ModelVersion, UUID> {
    Optional<ModelVersion> findByActiveTrue();
    Optional<ModelVersion> findByVersion(String version);

    @Query("select m.id from ModelVersion m where m.version = :version")
    Optional<UUID> findIdByVersion(@Param("version") String version);
}
