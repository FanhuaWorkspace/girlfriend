package moe.fanhua.girlfriend.persona.schema;

import moe.fanhua.girlfriend.persona.PersonaConfig;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * schema 驱动的章节 → PersonaConfig 映射引擎。
 *
 * 映射目标与抽取方式都来自 character-schema.yaml，代码里不再有"哪个章节对应哪个字段"的 switch。
 */
@Component
public class SectionMapper {

    private static final Pattern NAME_LINE = Pattern.compile(
            "(?:中文姓名|中文名|本名|全名|名字|姓名|名称|name)\\s*[:：]\\s*([^\\n]{1,32})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern KV = Pattern.compile("^\\s*([A-Za-z_]+)\\s*[:：=]\\s*(.+)$");

    private final SectionSchemaRegistry registry;

    public SectionMapper(SectionSchemaRegistry registry) {
        this.registry = registry;
    }

    /** 章节输入：避免 schema 包反向依赖 definition 包。 */
    public record SectionInput(String key, String content) {
    }

    public PersonaConfig map(PersonaConfig base, List<SectionInput> sections) {
        String name = extractName(sections, base.name());

        String background = trimTo(join(sections, CharacterSchema.MapTarget.BACKGROUND), 2000);
        if (background == null) {
            background = base.background();
        }

        String languageStyle = trimTo(join(sections, CharacterSchema.MapTarget.LANGUAGE_STYLE), 500);
        if (languageStyle == null) {
            languageStyle = base.languageStyle();
        }

        List<String> traits = extractTraits(sections);
        if (traits.size() < 3) {
            traits = base.traits();
        }

        PersonaConfig.ReplyLength replyLength = base.replyLength();
        PersonaConfig.EmojiLevel emojiLevel = base.emojiLevel();
        PersonaConfig.Proactiveness proactiveness = base.proactiveness();

        for (SectionInput section : sections) {
            if (!isKvEnum(section.key())) {
                continue;
            }
            for (String line : section.content().split("\n")) {
                Matcher m = KV.matcher(line);
                if (!m.find()) {
                    continue;
                }
                String k = m.group(1).toLowerCase(Locale.ROOT);
                String v = m.group(2).strip().toUpperCase(Locale.ROOT);
                switch (k) {
                    case "replylength" -> replyLength = enumOr(PersonaConfig.ReplyLength.class, v, replyLength);
                    case "emojilevel" -> emojiLevel = enumOr(PersonaConfig.EmojiLevel.class, v, emojiLevel);
                    case "proactiveness" -> proactiveness = enumOr(PersonaConfig.Proactiveness.class, v, proactiveness);
                    default -> {
                        // Big Five 等非枚举字段：保留在章节里，不写 config
                    }
                }
            }
        }

        return new PersonaConfig(name, background, traits, languageStyle, base.catchphrases(),
                replyLength, emojiLevel, proactiveness, base.boundaries());
    }

    // ---------------------------------------------------------------- 抽取

    private String extractName(List<SectionInput> sections, String fallback) {
        for (SectionInput section : sections) {
            if (!targets(section.key(), CharacterSchema.MapTarget.NAME)) {
                continue;
            }
            Matcher m = NAME_LINE.matcher(section.content());
            if (m.find()) {
                return m.group(1).strip();
            }
        }
        return fallback;
    }

    private String join(List<SectionInput> sections, CharacterSchema.MapTarget target) {
        StringBuilder sb = new StringBuilder();
        for (SectionInput section : sections) {
            if (!targets(section.key(), target) || section.content() == null || section.content().isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append(section.content().strip());
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    private boolean targets(String key, CharacterSchema.MapTarget target) {
        return registry.byKey(key)
                .filter(CharacterSchema.SectionType::maps)
                .map(t -> t.map().target() == target)
                .orElse(false);
    }

    private boolean isKvEnum(String key) {
        return registry.byKey(key)
                .filter(CharacterSchema.SectionType::maps)
                .map(t -> t.map().extract() == CharacterSchema.Extract.KV_ENUM)
                .orElse(false);
    }

    /**
     * 特质抽取：若任意目标章节使用列表，则只取列表项（散文段落忽略）。
     * 列表项优先取冒号前的短词（「知性：喜欢理解…」→ 知性），没有冒号再按顿号/逗号拆。
     */
    private List<String> extractTraits(List<SectionInput> sections) {
        List<SectionInput> candidates = new ArrayList<>();
        boolean hasBullets = false;
        for (SectionInput section : sections) {
            if (!targets(section.key(), CharacterSchema.MapTarget.TRAITS) || section.content() == null) {
                continue;
            }
            candidates.add(section);
            for (String line : section.content().split("\n")) {
                String t = line.strip();
                if (t.startsWith("- ") || t.startsWith("* ")) {
                    hasBullets = true;
                    break;
                }
            }
        }

        Set<String> result = new LinkedHashSet<>();
        for (SectionInput section : candidates) {
            for (String rawLine : section.content().split("\n")) {
                String line = rawLine.strip();
                boolean bullet = line.startsWith("- ") || line.startsWith("* ");
                if (hasBullets && !bullet) {
                    continue;
                }
                line = line.replaceAll("^[-*\\s]+", "").strip();
                if (line.isEmpty() || line.endsWith("：") || line.endsWith(":")) {
                    continue;
                }
                int colon = indexOfColon(line);
                String head = colon > 0 ? line.substring(0, colon).strip() : line;
                for (String piece : head.split("[、,，;；]")) {
                    String candidate = piece.strip();
                    if (candidate.isEmpty() || candidate.contains("。") || candidate.length() > 16) {
                        continue;
                    }
                    result.add(candidate);
                    if (result.size() >= 8) {
                        return new ArrayList<>(result);
                    }
                }
            }
        }
        return new ArrayList<>(result);
    }

    private static int indexOfColon(String line) {
        int zh = line.indexOf('：');
        int en = line.indexOf(':');
        if (zh < 0) {
            return en;
        }
        return en < 0 ? zh : Math.min(zh, en);
    }

    private static String trimTo(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static <E extends Enum<E>> E enumOr(Class<E> type, String value, E fallback) {
        try {
            return Enum.valueOf(type, value);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }
}
