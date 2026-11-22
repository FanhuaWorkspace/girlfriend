package moe.fanhua.girlfriend.persona;

import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.common.json.JsonCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 人格加载、校验、版本化。
 */
@Service
public class PersonaService {

    private static final Logger log = LoggerFactory.getLogger(PersonaService.class);

    private final PersonaRepository repository;
    private final PersonaVersionRepository versionRepository;
    private final moe.fanhua.girlfriend.persona.definition.DefinitionSyncService definitionSyncService;

    public PersonaService(PersonaRepository repository, PersonaVersionRepository versionRepository,
                          moe.fanhua.girlfriend.persona.definition.DefinitionSyncService definitionSyncService) {
        this.repository = repository;
        this.versionRepository = versionRepository;
        this.definitionSyncService = definitionSyncService;
    }

    @Transactional(readOnly = true)
    public PersonaView active() {
        return toView(activeEntity());
    }

    @Transactional(readOnly = true)
    public PersonaEntity activeEntity() {
        return repository.findByEnabledTrueOrderByIdAsc().stream()
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "没有启用的人格"));
    }

    @Transactional(readOnly = true)
    public List<PersonaView> list() {
        return repository.findAll().stream().map(this::toView).toList();
    }

    /**
     * 全局切换活动角色（方案 X）：目标 enabled=1，其余 enabled=0。
     * 行锁保证并发切换不会出现两个活动角色。
     */
    @Transactional
    public PersonaView switchActive(String publicId) {
        PersonaEntity target = repository.findByPublicIdForUpdate(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "角色不存在"));
        if (target.isEnabled()) {
            return toView(target);
        }
        for (PersonaEntity other : repository.findByEnabledTrueOrderByIdAsc()) {
            other.disable();
            repository.save(other);
        }
        target.enable();
        repository.save(target);
        log.info("active persona switched to {}", publicId);
        return toView(target);
    }

    @Transactional(readOnly = true)
    public PersonaView get(String publicId) {
        return toView(find(publicId));
    }

    @Transactional
    public PersonaView update(String publicId, PersonaConfig config, String changeNote) {
        List<String> errors = config.validate();
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, String.join("; ", errors));
        }
        PersonaEntity entity = find(publicId);
        String json = JsonCodec.write(config);
        entity.applyConfig(config.name(), json);
        repository.save(entity);
        versionRepository.save(new PersonaVersionEntity(
                entity.getId(), entity.getCurrentVersion(), json,
                changeNote == null || changeNote.isBlank() ? "update" : changeNote));
        definitionSyncService.recordActiveFromConfig(entity, json, "manual edit via PUT");
        log.info("persona updated publicId={} version={}", publicId, entity.getCurrentVersion());
        return toView(entity);
    }

    @Transactional
    public PersonaView rollback(String publicId, int version) {
        PersonaEntity entity = find(publicId);
        PersonaVersionEntity target = versionRepository.findByPersonaIdAndVersion(entity.getId(), version)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "版本不存在"));
        PersonaConfig config = JsonCodec.read(target.getConfig(), PersonaConfig.class);
        entity.applyConfig(config.name(), target.getConfig());
        repository.save(entity);
        versionRepository.save(new PersonaVersionEntity(
                entity.getId(), entity.getCurrentVersion(), target.getConfig(), "rollback to v" + version));
        definitionSyncService.recordActiveFromConfig(entity, target.getConfig(), "rollback to v" + version);
        return toView(entity);
    }

    @Transactional(readOnly = true)
    public List<Integer> versions(String publicId) {
        PersonaEntity entity = find(publicId);
        return versionRepository.findByPersonaIdOrderByVersionDesc(entity.getId())
                .stream().map(PersonaVersionEntity::getVersion).toList();
    }

    private PersonaEntity find(String publicId) {
        return repository.findByPublicId(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "人格不存在"));
    }

    private PersonaView toView(PersonaEntity entity) {
        PersonaConfig config = JsonCodec.read(entity.getConfig(), PersonaConfig.class);
        return new PersonaView(entity.getPublicId(), entity.getName(), entity.getCurrentVersion(),
                entity.isEnabled(), config);
    }
}
