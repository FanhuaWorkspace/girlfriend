package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import moe.fanhua.girlfriend.persona.PersonaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 把已有 persona 配置回填成 v1 定义版本（只对没有任何定义版本的角色执行）。
 * 幂等：已存在版本则跳过。
 */
@Component
public class DefinitionBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DefinitionBackfillRunner.class);

    private final PersonaRepository personaRepository;
    private final PersonaDefinitionVersionRepository versionRepository;
    private final PersonaDefinitionSectionRepository sectionRepository;
    private final TransactionTemplate tx;

    public DefinitionBackfillRunner(PersonaRepository personaRepository,
                                    PersonaDefinitionVersionRepository versionRepository,
                                    PersonaDefinitionSectionRepository sectionRepository,
                                    TransactionTemplate tx) {
        this.personaRepository = personaRepository;
        this.versionRepository = versionRepository;
        this.sectionRepository = sectionRepository;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> {
            for (PersonaEntity persona : personaRepository.findAll()) {
                if (versionRepository.existsByPersonaId(persona.getId())) {
                    continue;
                }
                String raw = persona.getConfig();
                List<DefinitionSections.Section> sections = fromConfig(raw);
                String normalized = JsonCodec.write(java.util.Map.of("sections", sections.stream()
                        .map(s -> java.util.Map.of("key", s.key(), "title", s.title(),
                                "order", s.order(), "known", s.known(), "content", s.content()))
                        .toList()));
                PersonaDefinitionVersionEntity version = PersonaDefinitionVersionEntity.create(
                        UUID.randomUUID().toString().replace("-", "").substring(0, 26),
                        persona.getId(), 1, DefinitionFormat.JSON.name(), raw, normalized,
                        CharacterDefinitionService.sha256(raw), "backfill from persona config");
                version.activate();
                versionRepository.save(version);
                for (DefinitionSections.Section s : sections) {
                    sectionRepository.save(PersonaDefinitionSectionEntity.create(
                            version.getId(), s.key(), s.title(), s.content(), s.order(), s.known()));
                }
                log.info("definition backfilled persona={} sections={}", persona.getPublicId(), sections.size());
            }
        });
    }

    private List<DefinitionSections.Section> fromConfig(String rawConfig) {
        List<DefinitionSections.Section> sections = new ArrayList<>();
        PersonaConfig config;
        try {
            config = JsonCodec.read(rawConfig, PersonaConfig.class);
        } catch (RuntimeException ex) {
            sections.add(new DefinitionSections.Section("custom", "原始配置", rawConfig, 0, false));
            return sections;
        }
        int order = 0;
        if (config.name() != null) {
            sections.add(new DefinitionSections.Section("identity", "基础身份",
                    "名字：" + config.name(), order++, true));
        }
        if (config.traits() != null && !config.traits().isEmpty()) {
            sections.add(new DefinitionSections.Section("personality", "人格特征",
                    String.join("、", config.traits()), order++, true));
        }
        if (config.background() != null) {
            sections.add(new DefinitionSections.Section("background", "个人背景", config.background(), order++, true));
        }
        if (config.languageStyle() != null) {
            sections.add(new DefinitionSections.Section("communication", "表达方式",
                    config.languageStyle(), order++, true));
        }
        StringBuilder params = new StringBuilder();
        params.append("replyLength: ").append(config.replyLength()).append('\n');
        params.append("emojiLevel: ").append(config.emojiLevel()).append('\n');
        params.append("proactiveness: ").append(config.proactiveness());
        sections.add(new DefinitionSections.Section("personality_parameters", "人格参数",
                params.toString(), order, true));
        return sections;
    }
}
