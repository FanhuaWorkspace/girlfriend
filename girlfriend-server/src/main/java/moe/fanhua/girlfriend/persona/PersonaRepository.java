package moe.fanhua.girlfriend.persona;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PersonaRepository extends JpaRepository<PersonaEntity, Long> {

    Optional<PersonaEntity> findByPublicId(String publicId);

    List<PersonaEntity> findByEnabledTrueOrderByIdAsc();
}
