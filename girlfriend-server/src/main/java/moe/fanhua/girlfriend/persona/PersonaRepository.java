package moe.fanhua.girlfriend.persona;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PersonaRepository extends JpaRepository<PersonaEntity, Long> {

    Optional<PersonaEntity> findByPublicId(String publicId);

    List<PersonaEntity> findByEnabledTrueOrderByIdAsc();

    /** 角色包导入时按名字复用已有角色，避免重复创建。 */
    Optional<PersonaEntity> findFirstByNameOrderByIdAsc(String name);

    /** 激活定义时串行化同一角色的并发写。 */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from PersonaEntity p where p.publicId = :publicId")
    Optional<PersonaEntity> findByPublicIdForUpdate(@org.springframework.data.repository.query.Param("publicId") String publicId);
}
