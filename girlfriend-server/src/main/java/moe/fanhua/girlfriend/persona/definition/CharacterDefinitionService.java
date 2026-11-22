package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import moe.fanhua.girlfriend.persona.PersonaRepository;
import moe.fanhua.girlfriend.persona.PersonaVersionEntity;
import moe.fanhua.girlfriend.persona.PersonaVersionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 角色定义接收层：
 * 导入 → 校验 → 解析 → 归一化 → 版本 → 持久化 → 激活。
 *
 * 约定：导入只产生 PENDING 版本，**不会**自动替换当前生效定义；
 * 只有显式 activate 才会写入 personas.config 并生效。
 */
@Service
public class CharacterDefinitionService {

    private static final Logger log = LoggerFactory.getLogger(CharacterDefinitionService.class);

    private final PersonaRepository personaRepository;
    private final PersonaVersionRepository personaVersionRepository;
    private final PersonaDefinitionVersionRepository versionRepository;
    private final PersonaDefinitionSectionRepository sectionRepository;
    private final DefinitionValidator validator;
    private final moe.fanhua.girlfriend.persona.schema.SectionMapper sectionMapper;

    public CharacterDefinitionService(PersonaRepository personaRepository,
                                      PersonaVersionRepository personaVersionRepository,
                                      PersonaDefinitionVersionRepository versionRepository,
                                      PersonaDefinitionSectionRepository sectionRepository,
                                      DefinitionValidator validator,
                                      moe.fanhua.girlfriend.persona.schema.SectionMapper sectionMapper) {
        this.personaRepository = personaRepository;
        this.personaVersionRepository = personaVersionRepository;
        this.versionRepository = versionRepository;
        this.sectionRepository = sectionRepository;
        this.validator = validator;
        this.sectionMapper = sectionMapper;
    }

    // ---------------------------------------------------------------- 视图

    public record SectionView(String key, String title, String content, int order, boolean known) {
    }

    public record VersionSummary(String publicId, int versionNumber, String sourceFormat, String status,
                                 String contentHash, int sectionCount, String note,
                                 Instant createdAt, Instant activatedAt) {
    }

    public record VersionDetail(String publicId, int versionNumber, String sourceFormat, String status,
                                String contentHash, String note, Instant createdAt, Instant activatedAt,
                                String rawContent, List<SectionView> sections) {
    }

    public record ImportResult(VersionSummary version, boolean duplicate) {
    }

    public record ValidationResult(int sectionCount, int unknownSectionCount,
                                   List<SectionView> sections, PersonaConfig previewConfig) {
    }

    // ---------------------------------------------------------------- 导入

    @Transactional
    public ImportResult importDefinition(String personaPublicId, DefinitionFormat format, String rawContent,
                                         String note) {
        PersonaEntity persona = findPersona(personaPublicId);
        DefinitionSections.Parsed parsed = validator.validate(rawContent, format);
        String hash = sha256(rawContent);

        return versionRepository.findFirstByPersonaIdAndContentHash(persona.getId(), hash)
                .map(existing -> {
                    log.info("definition duplicate persona={} version={}", personaPublicId, existing.getVersionNumber());
                    return new ImportResult(summary(existing), true);
                })
                .orElseGet(() -> {
                    int next = versionRepository.maxVersionNumber(persona.getId()) + 1;
                    String normalized = normalizeJson(parsed.sections());
                    PersonaDefinitionVersionEntity version = versionRepository.save(
                            PersonaDefinitionVersionEntity.create(newPublicId(), persona.getId(), next,
                                    format.name(), rawContent, normalized, hash, note));
                    saveSections(version.getId(), parsed.sections());
                    log.info("definition imported persona={} version={} format={} sections={}",
                            personaPublicId, next, format, parsed.sections().size());
                    return new ImportResult(summary(version), false);
                });
    }

    @Transactional(readOnly = true)
    public ValidationResult validateOnly(DefinitionFormat format, String rawContent) {
        DefinitionSections.Parsed parsed = validator.validate(rawContent, format);
        PersonaConfig base = JsonCodec.read(findActivePersona().getConfig(), PersonaConfig.class);
        PersonaConfig preview = sectionMapper.map(base, inputs(parsed.sections()));
        int unknown = (int) parsed.sections().stream().filter(s -> !s.known()).count();
        return new ValidationResult(parsed.sections().size(), unknown,
                parsed.sections().stream().map(this::sectionView).toList(), preview);
    }

    // ---------------------------------------------------------------- 读取

    @Transactional(readOnly = true)
    public List<VersionSummary> listVersions(String personaPublicId) {
        PersonaEntity persona = findPersona(personaPublicId);
        List<VersionSummary> result = new ArrayList<>();
        for (PersonaDefinitionVersionEntity v : versionRepository.findByPersonaIdOrderByVersionNumberDesc(persona.getId())) {
            result.add(summary(v));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public VersionDetail current(String personaPublicId) {
        PersonaEntity persona = findPersona(personaPublicId);
        PersonaDefinitionVersionEntity version = versionRepository
                .findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(persona.getId(), "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "该角色还没有生效的定义版本"));
        return detail(version);
    }

    @Transactional(readOnly = true)
    public VersionDetail detail(String personaPublicId, String versionPublicId) {
        PersonaEntity persona = findPersona(personaPublicId);
        PersonaDefinitionVersionEntity version = versionRepository.findByPublicId(versionPublicId)
                .filter(v -> v.getPersonaId().equals(persona.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "定义版本不存在"));
        return detail(version);
    }

    // ---------------------------------------------------------------- 激活

    @Transactional
    public VersionDetail activate(String personaPublicId, String versionPublicId) {
        // 行锁串行化：并发激活同一角色时不会出现两个 ACTIVE
        PersonaEntity persona = personaRepository.findByPublicIdForUpdate(personaPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "角色不存在"));
        PersonaDefinitionVersionEntity target = versionRepository.findByPublicId(versionPublicId)
                .filter(v -> v.getPersonaId().equals(persona.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "定义版本不存在"));

        if ("ACTIVE".equals(target.getStatus())) {
            return detail(target);
        }

        List<DefinitionSections.Section> sections = loadSections(target.getId());
        PersonaConfig base = JsonCodec.read(persona.getConfig(), PersonaConfig.class);
        PersonaConfig merged = sectionMapper.map(base, inputs(sections));
        List<String> errors = merged.validate();
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "定义无法生效（字段不完整）：" + String.join("; ", errors));
        }

        versionRepository.findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(persona.getId(), "ACTIVE")
                .ifPresent(current -> {
                    current.archive();
                    versionRepository.save(current);
                });

        target.activate();
        versionRepository.save(target);

        String json = JsonCodec.write(merged);
        persona.applyConfig(merged.name(), json);
        personaRepository.save(persona);
        personaVersionRepository.save(new PersonaVersionEntity(persona.getId(), persona.getCurrentVersion(), json,
                "activate definition v" + target.getVersionNumber()));

        log.info("definition activated persona={} version={} personaVersion={}",
                personaPublicId, target.getVersionNumber(), persona.getCurrentVersion());
        return detail(target);
    }

    // ---------------------------------------------------------------- 内部

    private java.util.List<moe.fanhua.girlfriend.persona.schema.SectionMapper.SectionInput> inputs(
            List<DefinitionSections.Section> sections) {
        return sections.stream()
                .map(s -> new moe.fanhua.girlfriend.persona.schema.SectionMapper.SectionInput(s.key(), s.content()))
                .toList();
    }

    private PersonaEntity findPersona(String publicId) {
        return personaRepository.findByPublicId(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "角色不存在"));
    }

    private PersonaEntity findActivePersona() {
        return personaRepository.findByEnabledTrueOrderByIdAsc().stream()
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "没有启用的人格"));
    }

    private void saveSections(Long versionId, List<DefinitionSections.Section> sections) {
        for (DefinitionSections.Section s : sections) {
            sectionRepository.save(PersonaDefinitionSectionEntity.create(
                    versionId, s.key(), s.title(), s.content(), s.order(), s.known()));
        }
    }

    private List<DefinitionSections.Section> loadSections(Long versionId) {
        return sectionRepository.findByVersionIdOrderBySectionOrderAsc(versionId).stream()
                .map(e -> new DefinitionSections.Section(e.getSectionKey(), e.getSectionTitle(),
                        e.getSectionContent(), e.getSectionOrder(), e.isKnown()))
                .toList();
    }

    private VersionDetail detail(PersonaDefinitionVersionEntity v) {
        return new VersionDetail(v.getPublicId(), v.getVersionNumber(), v.getSourceFormat(), v.getStatus(),
                v.getContentHash(), v.getNote(), v.getCreatedAt(), v.getActivatedAt(),
                v.getRawContent(), loadSections(v.getId()).stream().map(this::sectionView).toList());
    }

    private VersionSummary summary(PersonaDefinitionVersionEntity v) {
        int count = sectionRepository.findByVersionIdOrderBySectionOrderAsc(v.getId()).size();
        return new VersionSummary(v.getPublicId(), v.getVersionNumber(), v.getSourceFormat(), v.getStatus(),
                v.getContentHash(), count, v.getNote(), v.getCreatedAt(), v.getActivatedAt());
    }

    private SectionView sectionView(DefinitionSections.Section s) {
        return new SectionView(s.key(), s.title(), s.content(), s.order(), s.known());
    }

    private String normalizeJson(List<DefinitionSections.Section> sections) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (DefinitionSections.Section s : sections) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", s.key());
            item.put("title", s.title());
            item.put("order", s.order());
            item.put("known", s.known());
            item.put("content", s.content());
            list.add(item);
        }
        return JsonCodec.write(Map.of("sections", list));
    }

    static String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    private String newPublicId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 26);
    }
}
