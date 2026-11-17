package moe.fanhua.girlfriend.proactive;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface ScheduledTaskLogRepository extends JpaRepository<ScheduledTaskLogEntity, Long> {

    boolean existsByTaskIdAndScheduledAt(Long taskId, Instant scheduledAt);

    long countByStatusAndCreatedAtGreaterThanEqual(String status, Instant since);

    List<ScheduledTaskLogEntity> findTop50ByTaskIdOrderByIdDesc(Long taskId);
}
