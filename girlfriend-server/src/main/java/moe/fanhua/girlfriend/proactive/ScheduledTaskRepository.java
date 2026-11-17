package moe.fanhua.girlfriend.proactive;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ScheduledTaskRepository extends JpaRepository<ScheduledTaskEntity, Long> {

    Optional<ScheduledTaskEntity> findByPublicId(String publicId);

    List<ScheduledTaskEntity> findByEnabledTrueAndPausedFalseAndNextRunAtLessThanEqualOrderByNextRunAtAsc(Instant now);

    List<ScheduledTaskEntity> findByUserIdOrderByIdDesc(Long userId);
}
