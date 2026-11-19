package moe.fanhua.girlfriend.persona.definition;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PersonaDefinitionSectionRepository extends JpaRepository<PersonaDefinitionSectionEntity, Long> {

    List<PersonaDefinitionSectionEntity> findByVersionIdOrderBySectionOrderAsc(Long versionId);

    void deleteByVersionId(Long versionId);
}
