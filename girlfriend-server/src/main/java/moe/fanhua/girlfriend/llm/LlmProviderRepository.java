package moe.fanhua.girlfriend.llm;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LlmProviderRepository extends JpaRepository<LlmProviderEntity, Long> {

    Optional<LlmProviderEntity> findByPublicId(String publicId);

    List<LlmProviderEntity> findByEnabledTrueOrderByIdAsc();

    boolean existsByName(String name);
}
