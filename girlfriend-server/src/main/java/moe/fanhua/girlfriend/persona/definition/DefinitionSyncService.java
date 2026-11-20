package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.persona.PersonaEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 保持不变量：**当前生效定义 == personas.config**。
 *
 * 旧接口（PUT /personas/{id}、rollback）直接改 config 时，调用这里同步写一个 ACTIVE 定义版本，
 * 避免定义与运行时配置漂移。
 */
@Service
public class DefinitionSyncService {

    private final PersonaDefinitionVersionRepository versionRepository;
    private final PersonaDefinitionSectionRepository sectionRepository;

    public DefinitionSyncService(PersonaDefinitionVersionRepository versionRepository,
                                 PersonaDefinitionSectionRepository sectionRepository) {
        this.versionRepository = versionRepository;
        this.sectionRepository = sectionRepository;
    }

    @Transactional
    public void recordActiveFromConfig(PersonaEntity persona, String configJson, String note) {
        String hash = CharacterDefinitionService.sha256(configJson);
        PersonaDefinitionVersionEntity current = versionRepository
                .findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(persona.getId(), "ACTIVE")
                .orElse(null);
        if (current != null && hash.equals(current.getContentHash())) {
            return; // 内容没变，无需新版本
        }
        if (current != null) {
            current.archive();
            versionRepository.save(current);
        }

        List<DefinitionSections.Section> sections = ConfigDefinitionBuilder.fromConfig(configJson);
        // 关键：旧接口只改核心字段，不能把 Bible 的补充章节（兴趣/外貌/价值观/自定义…）丢掉。
        // 新版本 = 核心字段（来自配置）+ 当前定义里的非核心章节（原样保留）。
        if (current != null) {
            java.util.Set<String> coreKeys = java.util.Set.of(
                    "identity", "personality", "background", "communication", "personality_parameters");
            for (PersonaDefinitionSectionEntity section : sectionRepository.findByVersionIdOrderBySectionOrderAsc(current.getId())) {
                if (coreKeys.contains(section.getSectionKey())) {
                    continue;
                }
                sections.add(new DefinitionSections.Section(section.getSectionKey(), section.getSectionTitle(),
                        section.getSectionContent(), section.getSectionOrder(), section.isKnown()));
            }
        }
        int next = versionRepository.maxVersionNumber(persona.getId()) + 1;
        PersonaDefinitionVersionEntity version = PersonaDefinitionVersionEntity.create(
                UUID.randomUUID().toString().replace("-", "").substring(0, 26),
                persona.getId(), next, DefinitionFormat.JSON.name(), configJson,
                ConfigDefinitionBuilder.normalizedJson(sections), hash,
                note == null ? "sync from persona config" : note);
        version.activate();
        versionRepository.save(version);
        for (DefinitionSections.Section s : sections) {
            sectionRepository.save(PersonaDefinitionSectionEntity.create(
                    version.getId(), s.key(), s.title(), s.content(), s.order(), s.known()));
        }
    }
}
