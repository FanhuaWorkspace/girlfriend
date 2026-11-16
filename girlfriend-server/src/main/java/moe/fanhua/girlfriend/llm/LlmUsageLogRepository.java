package moe.fanhua.girlfriend.llm;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LlmUsageLogRepository extends JpaRepository<LlmUsageLogEntity, Long> {

    List<LlmUsageLogEntity> findTop50ByOrderByIdDesc();
}
