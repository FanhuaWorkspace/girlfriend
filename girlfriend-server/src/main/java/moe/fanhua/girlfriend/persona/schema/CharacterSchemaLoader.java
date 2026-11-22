package moe.fanhua.girlfriend.persona.schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 从 classpath 加载 character-schema.yaml；失败时回落到内置 schema，保证应用可启动。
 */
@Component
public class CharacterSchemaLoader {

    private static final Logger log = LoggerFactory.getLogger(CharacterSchemaLoader.class);

    public CharacterSchema load() {
        try (InputStream in = new ClassPathResource("character-schema.yaml").getInputStream()) {
            Object loaded = new Yaml().load(in);
            if (!(loaded instanceof Map<?, ?> root)) {
                throw new IllegalStateException("schema 顶层必须是映射");
            }
            CharacterSchema schema = parse(root);
            validate(schema);
            log.info("character schema loaded version={} sections={}", schema.version(), schema.sections().size());
            return schema;
        } catch (Exception ex) {
            log.warn("character schema 加载失败，使用内置默认 schema: {}", ex.getMessage());
            return fallback();
        }
    }

    private CharacterSchema parse(Map<?, ?> root) {
        int version = root.get("version") instanceof Number n ? n.intValue() : 1;
        List<CharacterSchema.SectionType> sections = new ArrayList<>();
        Object rawSections = root.get("sections");
        if (!(rawSections instanceof List<?> list)) {
            throw new IllegalStateException("schema.sections 必须是列表");
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            String key = str(m.get("key"));
            String label = str(m.get("label"));
            List<String> aliases = new ArrayList<>();
            if (m.get("aliases") instanceof List<?> a) {
                for (Object alias : a) {
                    if (alias != null) {
                        aliases.add(String.valueOf(alias).strip());
                    }
                }
            }
            boolean multi = !"single".equalsIgnoreCase(str(m.get("cardinality")));
            CharacterSchema.PromptPolicy prompt = policy(str(m.get("prompt")));
            CharacterSchema.MapRule map = map(m.get("map"));
            double weight = m.get("budgetWeight") instanceof Number w ? w.doubleValue() : 1.0;
            boolean dynamicKey = Boolean.TRUE.equals(m.get("dynamicKey"));
            sections.add(new CharacterSchema.SectionType(key, label, aliases, multi, prompt, map, weight, dynamicKey));
        }
        return new CharacterSchema(version, List.copyOf(sections));
    }

    private CharacterSchema.MapRule map(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) {
            return null;
        }
        CharacterSchema.MapTarget target = mapTarget(str(m.get("target")));
        CharacterSchema.Extract extract = extract(str(m.get("extract")));
        return target == null ? null : new CharacterSchema.MapRule(target, extract);
    }

    private CharacterSchema.PromptPolicy policy(String value) {
        return switch (value == null ? "" : value.toUpperCase()) {
            case "CORE" -> CharacterSchema.PromptPolicy.CORE;
            case "NEVER" -> CharacterSchema.PromptPolicy.NEVER;
            default -> CharacterSchema.PromptPolicy.SUPPLEMENT;
        };
    }

    private CharacterSchema.MapTarget mapTarget(String value) {
        if (value == null) {
            return null;
        }
        return switch (value) {
            case "name" -> CharacterSchema.MapTarget.NAME;
            case "traits" -> CharacterSchema.MapTarget.TRAITS;
            case "background" -> CharacterSchema.MapTarget.BACKGROUND;
            case "languageStyle" -> CharacterSchema.MapTarget.LANGUAGE_STYLE;
            case "replyLength" -> CharacterSchema.MapTarget.REPLY_LENGTH;
            case "emojiLevel" -> CharacterSchema.MapTarget.EMOJI_LEVEL;
            case "proactiveness" -> CharacterSchema.MapTarget.PROACTIVENESS;
            case "boundaries" -> CharacterSchema.MapTarget.BOUNDARIES;
            default -> null;
        };
    }

    private CharacterSchema.Extract extract(String value) {
        if (value == null) {
            return CharacterSchema.Extract.TEXT;
        }
        return switch (value.replace('_', '-').toLowerCase()) {
            case "name-line" -> CharacterSchema.Extract.NAME_LINE;
            case "bullet-head" -> CharacterSchema.Extract.BULLET_HEAD;
            case "join" -> CharacterSchema.Extract.JOIN;
            case "kv-enum" -> CharacterSchema.Extract.KV_ENUM;
            default -> CharacterSchema.Extract.TEXT;
        };
    }

    private void validate(CharacterSchema schema) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (CharacterSchema.SectionType s : schema.sections()) {
            if (s.key() == null || s.key().isBlank()) {
                throw new IllegalStateException("章节缺少 key");
            }
            if (!keys.add(s.key())) {
                throw new IllegalStateException("重复的章节 key: " + s.key());
            }
        }
        for (String required : List.of("identity", "personality", "background", "communication", "custom")) {
            if (!keys.contains(required)) {
                throw new IllegalStateException("缺少必需章节: " + required);
            }
        }
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value).strip();
    }

    /** 内置最小 schema（仅当 YAML 不可用时） */
    private CharacterSchema fallback() {
        List<CharacterSchema.SectionType> sections = new ArrayList<>();
        sections.add(new CharacterSchema.SectionType("identity", "基础身份", List.of("身份", "姓名", "名字"),
                true, CharacterSchema.PromptPolicy.CORE,
                new CharacterSchema.MapRule(CharacterSchema.MapTarget.NAME, CharacterSchema.Extract.NAME_LINE), 1.0, false));
        sections.add(new CharacterSchema.SectionType("personality", "人格特征", List.of("人格", "性格"),
                true, CharacterSchema.PromptPolicy.CORE,
                new CharacterSchema.MapRule(CharacterSchema.MapTarget.TRAITS, CharacterSchema.Extract.BULLET_HEAD), 1.0, false));
        sections.add(new CharacterSchema.SectionType("personality_parameters", "人格参数", List.of("人格参数"),
                true, CharacterSchema.PromptPolicy.CORE,
                new CharacterSchema.MapRule(CharacterSchema.MapTarget.REPLY_LENGTH, CharacterSchema.Extract.KV_ENUM), 1.0, false));
        sections.add(new CharacterSchema.SectionType("background", "个人背景", List.of("背景"),
                true, CharacterSchema.PromptPolicy.CORE,
                new CharacterSchema.MapRule(CharacterSchema.MapTarget.BACKGROUND, CharacterSchema.Extract.JOIN), 1.0, false));
        sections.add(new CharacterSchema.SectionType("interests", "兴趣爱好", List.of("兴趣", "爱好"),
                true, CharacterSchema.PromptPolicy.SUPPLEMENT, null, 1.0, false));
        sections.add(new CharacterSchema.SectionType("appearance", "外貌", List.of("外貌"),
                true, CharacterSchema.PromptPolicy.SUPPLEMENT, null, 1.0, false));
        sections.add(new CharacterSchema.SectionType("communication", "表达方式", List.of("表达", "沟通"),
                true, CharacterSchema.PromptPolicy.CORE,
                new CharacterSchema.MapRule(CharacterSchema.MapTarget.LANGUAGE_STYLE, CharacterSchema.Extract.JOIN), 1.0, false));
        sections.add(new CharacterSchema.SectionType("values", "价值观", List.of("价值观"),
                true, CharacterSchema.PromptPolicy.SUPPLEMENT, null, 1.0, false));
        sections.add(new CharacterSchema.SectionType("autonomy", "自主规则", List.of("自主"),
                true, CharacterSchema.PromptPolicy.SUPPLEMENT, null, 0.9, false));
        sections.add(new CharacterSchema.SectionType("consistency", "一致性", List.of("一致性"),
                true, CharacterSchema.PromptPolicy.SUPPLEMENT, null, 0.8, false));
        sections.add(new CharacterSchema.SectionType("custom", "自定义", List.of(),
                true, CharacterSchema.PromptPolicy.SUPPLEMENT, null, 0.6, true));
        return new CharacterSchema(1, List.copyOf(sections));
    }
}
