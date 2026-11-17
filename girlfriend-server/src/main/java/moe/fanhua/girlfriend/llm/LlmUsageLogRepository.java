package moe.fanhua.girlfriend.llm;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface LlmUsageLogRepository extends JpaRepository<LlmUsageLogEntity, Long> {

    List<LlmUsageLogEntity> findTop50ByOrderByIdDesc();

    @Query(value = """
            SELECT DATE(created_at) AS d,
                   COUNT(*) AS requests,
                   COALESCE(SUM(total_tokens), 0) AS tokens
            FROM llm_usage_logs
            WHERE created_at >= :since
            GROUP BY DATE(created_at)
            ORDER BY d
            """, nativeQuery = true)
    List<Object[]> dailySince(@Param("since") Instant since);
}
