package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.persona.PersonaConfig;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把章节内容映射到运行时 PersonaConfig。
 *
 * 规则：
 * - 同名章节可能有多段（Bible 用 2.1 / 2.2 / 2.3 拆分），需要聚合而不是「后者覆盖前者」；
 * - 只覆盖定义里明确给出的字段；未给出的保留原值；
 * - 未映射的章节不丢——仍在 section 表里，由 Provider 注入 Prompt。
 */
public final class DefinitionNormalizer {

    /** 名字行：支持「中文姓名：」「姓名：」「name:」等 */
    private static final Pattern NAME_LINE = Pattern.compile(
            "(?:中文姓名|中文名|本名|全名|名字|姓名|名称|name)\\s*[:：]\\s*([^\\n]{1,32})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern KV = Pattern.compile("^\\s*([A-Za-z_]+)\\s*[:：=]\\s*(.+)$");

    private DefinitionNormalizer() {
    }

    public static PersonaConfig merge(PersonaConfig base, List<DefinitionSections.Section> sections) {
        String name = firstMatch(sections, "identity", NAME_LINE, base.name());
        String background = trimTo(join(sections, "background"), 2000);
        if (background == null) {
            background = base.background();
        }
        List<String> traits = traits(sections);
        if (traits.size() < 3) {
            traits = base.traits();
        }
        String languageStyle = trimTo(join(sections, "communication"), 500);
        if (languageStyle == null) {
            languageStyle = base.languageStyle();
        }

        PersonaConfig.ReplyLength replyLength = base.replyLength();
        PersonaConfig.EmojiLevel emojiLevel = base.emojiLevel();
        PersonaConfig.Proactiveness proactiveness = base.proactiveness();
        for (DefinitionSections.Section s : sections) {
            if (!"personality_parameters".equals(s.key())) {
                continue;
            }
            for (String line : s.content().split("\n")) {
                Matcher m = KV.matcher(line);
                if (!m.find()) {
                    continue;
                }
                String k = m.group(1).toLowerCase(Locale.ROOT);
                String v = m.group(2).strip().toUpperCase(Locale.ROOT);
                if (k.equals("replylength")) {
                    replyLength = enumOr(PersonaConfig.ReplyLength.class, v, replyLength);
                } else if (k.equals("emojilevel")) {
                    emojiLevel = enumOr(PersonaConfig.EmojiLevel.class, v, emojiLevel);
                } else if (k.equals("proactiveness")) {
                    proactiveness = enumOr(PersonaConfig.Proactiveness.class, v, proactiveness);
                }
            }
        }

        return new PersonaConfig(name, background, traits, languageStyle, base.catchphrases(),
                replyLength, emojiLevel, proactiveness, base.boundaries());
    }

    private static String firstMatch(List<DefinitionSections.Section> sections, String key,
                                     Pattern pattern, String fallback) {
        for (DefinitionSections.Section s : sections) {
            if (!key.equals(s.key())) {
                continue;
            }
            Matcher m = pattern.matcher(s.content());
            if (m.find()) {
                return m.group(1).strip();
            }
        }
        return fallback;
    }

    private static String join(List<DefinitionSections.Section> sections, String key) {
        StringBuilder sb = new StringBuilder();
        for (DefinitionSections.Section s : sections) {
            if (!key.equals(s.key()) || s.content() == null || s.content().isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append(s.content().strip());
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    /**
     * 从 personality 章节抽取短特质词。
     * 若任意 personality 章节使用列表，则只取列表项（散文段落整体忽略）；
     * 列表项优先取冒号前的词（「知性：喜欢理解…」→ 知性）。
     */
    private static List<String> traits(List<DefinitionSections.Section> sections) {
        java.util.List<String> personalitySections = new java.util.ArrayList<>();
        boolean hasBullets = false;
        for (DefinitionSections.Section s : sections) {
            if (!"personality".equals(s.key()) || s.content() == null) {
                continue;
            }
            personalitySections.add(s.content());
            for (String line : s.content().split("\n")) {
                String t = line.strip();
                if (t.startsWith("- ") || t.startsWith("* ")) {
                    hasBullets = true;
                    break;
                }
            }
        }

        Set<String> result = new LinkedHashSet<>();
        for (String content : personalitySections) {
            for (String rawLine : content.split("\n")) {
                String line = rawLine.strip();
                boolean bullet = line.startsWith("- ") || line.startsWith("* ");
                if (hasBullets && !bullet) {
                    continue;
                }
                line = line.replaceAll("^[-*\\s]+", "").strip();
                if (line.isEmpty() || line.endsWith("：") || line.endsWith(":")) {
                    continue;
                }
                // 先取「知性：解释…」冒号前的词；没有冒号再按顿号/逗号拆并列特质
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
