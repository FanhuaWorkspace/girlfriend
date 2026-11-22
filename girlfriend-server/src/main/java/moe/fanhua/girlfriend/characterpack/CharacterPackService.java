package moe.fanhua.girlfriend.characterpack;

import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import moe.fanhua.girlfriend.persona.PersonaRepository;
import moe.fanhua.girlfriend.persona.definition.CharacterDefinitionService;
import moe.fanhua.girlfriend.persona.definition.DefinitionFormat;
import moe.fanhua.girlfriend.persona.schema.SectionSchemaRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 角色包导入：manifest（元数据/默认参数）+ bible（角色定义正文）。
 *
 * 导入只生成 PENDING 定义版本；manifest 里 activate=true 时才激活。
 */
@Service
public class CharacterPackService {

    private static final Logger log = LoggerFactory.getLogger(CharacterPackService.class);

    private final PersonaRepository personaRepository;
    private final CharacterDefinitionService definitionService;
    private final SectionSchemaRegistry schemaRegistry;

    public CharacterPackService(PersonaRepository personaRepository,
                                CharacterDefinitionService definitionService,
                                SectionSchemaRegistry schemaRegistry) {
        this.personaRepository = personaRepository;
        this.definitionService = definitionService;
        this.schemaRegistry = schemaRegistry;
    }

    public record ImportRequest(String manifest, String bible) {
    }

    public record ImportResult(String personaPublicId, boolean personaCreated, int versionNumber,
                               String versionPublicId, String status, boolean duplicate) {
    }

    @Transactional
    public ImportResult importPack(ImportRequest request) {
        if (request == null || request.manifest() == null || request.manifest().isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "缺少 manifest");
        }
        if (request.bible() == null || request.bible().isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "缺少 bible 正文");
        }
        Map<?, ?> manifest = parseManifest(request.manifest());

        String name = text(manifest.get("name"));
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "manifest 缺少 name");
        }
        int schemaVersion = integer(manifest.get("schemaVersion"), -1);
        if (schemaVersion != schemaRegistry.schema().version()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "schema 版本不兼容：pack=" + schemaVersion + " runtime=" + schemaRegistry.schema().version());
        }
        DefinitionFormat format;
        try {
            format = DefinitionFormat.fromString(text(manifest.get("format")) == null ? "MARKDOWN" : text(manifest.get("format")));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, ex.getMessage());
        }

        String requestedPublicId = text(manifest.get("personaPublicId"));
        PersonaEntity persona;
        String personaPublicId;
        boolean created = false;
        if (requestedPublicId == null || requestedPublicId.isBlank()) {
            // 同名角色已存在则复用，避免重复导入建出多个角色
            var existing = personaRepository.findFirstByNameOrderByIdAsc(name);
            if (existing.isPresent()) {
                persona = existing.get();
                personaPublicId = persona.getPublicId();
            } else {
                persona = createPersona(name, manifest);
                personaPublicId = persona.getPublicId();
                created = true;
            }
        } else {
            persona = personaRepository.findByPublicId(requestedPublicId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "目标角色不存在: " + requestedPublicId));
            personaPublicId = requestedPublicId;
        }

        String note = "character-pack " + text(manifest.get("version"));
        var result = definitionService.importDefinition(personaPublicId, format, request.bible(), note);

        boolean activate = Boolean.TRUE.equals(manifest.get("activate"));
        String status = result.version().status();
        if (activate && !result.duplicate()) {
            var activated = definitionService.activate(personaPublicId, result.version().publicId());
            status = activated.status();
        }
        log.info("character pack imported pack={} persona={} version={} created={}",
                name, personaPublicId, result.version().versionNumber(), created);
        return new ImportResult(personaPublicId, created, result.version().versionNumber(),
                result.version().publicId(), status, result.duplicate());
    }

    private PersonaEntity createPersona(String name, Map<?, ?> manifest) {
        Map<?, ?> defaults = manifest.get("defaults") instanceof Map<?, ?> d ? d : Map.of();
        List<String> traits = stringList(defaults.get("traits"));
        if (traits.size() < 3) {
            traits = List.of("温和", "好奇", "有边界感");
        }
        List<String> boundaries = stringList(defaults.get("boundaries"));
        if (boundaries.isEmpty()) {
            boundaries = List.of("遵守角色定义中的设定边界");
        }
        PersonaConfig config = new PersonaConfig(
                name,
                text(defaults.get("background")) == null ? "由角色包导入。" : text(defaults.get("background")),
                traits,
                text(defaults.get("languageStyle")) == null ? "自然、简洁" : text(defaults.get("languageStyle")),
                List.of(),
                enumOrDefault(PersonaConfig.ReplyLength.class, text(defaults.get("replyLength")), PersonaConfig.ReplyLength.MEDIUM),
                enumOrDefault(PersonaConfig.EmojiLevel.class, text(defaults.get("emojiLevel")), PersonaConfig.EmojiLevel.LOW),
                enumOrDefault(PersonaConfig.Proactiveness.class, text(defaults.get("proactiveness")), PersonaConfig.Proactiveness.NORMAL),
                boundaries);
        List<String> errors = config.validate();
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "manifest defaults 非法：" + String.join("; ", errors));
        }
        String publicId = UUID.randomUUID().toString().replace("-", "").substring(0, 26);
        PersonaEntity persona = PersonaEntity.create(publicId, name, JsonCodec.write(config), false);
        return personaRepository.save(persona);
    }

    private Map<?, ?> parseManifest(String yaml) {
        try {
            Object loaded = new Yaml().load(yaml);
            if (!(loaded instanceof Map<?, ?> map)) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "manifest 必须是 YAML 映射");
            }
            return map;
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "manifest 解析失败：" + ex.getMessage());
        }
    }

    private List<String> stringList(Object raw) {
        List<String> result = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        }
        return result;
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value).strip();
    }

    private int integer(Object value, int fallback) {
        return value instanceof Number n ? n.intValue() : fallback;
    }

    private <E extends Enum<E>> E enumOrDefault(Class<E> type, String value, E fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase());
        } catch (RuntimeException ex) {
            return fallback;
        }
    }
}
