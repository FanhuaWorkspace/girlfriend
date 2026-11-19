package moe.fanhua.girlfriend.persona.definition;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PersonaDefinitionVersionRepository extends JpaRepository<PersonaDefinitionVersionEntity, Long> {

    Optional<PersonaDefinitionVersionEntity> findByPublicId(String publicId);

    List<PersonaDefinitionVersionEntity> findByPersonaIdOrderByVersionNumberDesc(Long personaId);

    Optional<PersonaDefinitionVersionEntity> findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(Long personaId,
                                                                                                   String status);

    Optional<PersonaDefinitionVersionEntity> findFirstByPersonaIdAndContentHash(Long personaId, String contentHash);

    boolean existsByPersonaId(Long personaId);

    @Query("select coalesce(max(v.versionNumber), 0) from PersonaDefinitionVersionEntity v where v.personaId = :personaId")
    int maxVersionNumber(@Param("personaId") Long personaId);
}
