package io.github.ltacode.aichatbot.training;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingExampleRepository extends JpaRepository<TrainingExample, UUID> {
    List<TrainingExample> findByDatasetVersionAndSplitOrderByIdAsc(String datasetVersion, DatasetSplit split);
}
