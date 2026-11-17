package moe.fanhua.girlfriend.memory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemoryRepository extends JpaRepository<MemoryEntity, Long> {

    Optional<MemoryEntity> findByPublicId(String publicId);

    List<MemoryEntity> findTop200ByUserIdAndStatusAndEnabledTrueOrderByUpdatedAtDesc(Long userId, String status);

    List<MemoryEntity> findByUserIdAndStatusOrderByUpdatedAtDesc(Long userId, String status);

    Page<MemoryEntity> findByUserIdAndStatus(Long userId, String status, Pageable pageable);

    long countByUserIdAndStatus(Long userId, String status);

    boolean existsByUserIdAndTypeAndContent(Long userId, String type, String content);
}
