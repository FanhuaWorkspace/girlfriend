package moe.fanhua.girlfriend.persona;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PersonaVersionRepository extends JpaRepository<PersonaVersionEntity, Long> {

    List<PersonaVersionEntity> findByPersonaIdOrderByVersionDesc(Long personaId);

    Optional<PersonaVersionEntity> findByPersonaIdAndVersion(Long personaId, int version);
}
