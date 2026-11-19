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
 * 只覆盖定义里明确给出的字段；未给出的字段保留原值。
 * 未映射的章节不会丢——它们仍在 section 表里，可由 Provider 读取。
 */
public final class DefinitionNormalizer {

    private static final Pattern NAME_LINE = Pattern.compile(
            "(?:名字|姓名|名称|name)\\s*[:：]\\s*([^\\n]{1,32})", Pattern.CASE_INSENSITIVE);
    private static final Pattern KV = Pattern.compile("^\\s*([A-Za-z_]+)\\s*[:：=]\\s*(.+)$");

    private DefinitionNormalizer() {
    }

    public static PersonaConfig merge(PersonaConfig base, List<DefinitionSections.Section> sections) {
        String name = base.name();
        String background = base.background();
        List<String> traits = base.traits() == null ? List.of() : new ArrayList<>(base.traits());
        String languageStyle = base.languageStyle();
        PersonaConfig.ReplyLength replyLength = base.replyLength();
        PersonaConfig.EmojiLevel emojiLevel = base.emojiLevel();
        PersonaConfig.Proactiveness proactiveness = base.proactiveness();

        for (DefinitionSections.Section s : sections) {
            switch (s.key()) {
                case "identity" -> {
                    Matcher m = NAME_LINE.matcher(s.content());
                    if (m.find()) {
                        name = m.group(1).strip();
                    }
                }
                case "background" -> background = trimTo(s.content(), 2000);
                case "personality" -> {
                    List<String> parsed = splitList(s.content());
                    if (!parsed.isEmpty()) {
                        traits = parsed;
                    }
                }
                case "communication" -> languageStyle = trimTo(s.content(), 500);
                case "personality_parameters" -> {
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
                default -> {
                    // values / interests / appearance / social / autonomy / consistency / custom
                    // 不塞进 config，避免超长；由 sections 表 + Provider 提供
                }
            }
        }

        return new PersonaConfig(name, background, traits, languageStyle, base.catchphrases(),
                replyLength, emojiLevel, proactiveness, base.boundaries());
    }

    private static List<String> splitList(String content) {
        Set<String> result = new LinkedHashSet<>();
        for (String piece : content.split("[、,，;；\\n]")) {
            String item = piece.replaceAll("^[-*\\s]+", "").strip();
            if (!item.isEmpty() && item.length() <= 40) {
                result.add(item);
            }
        }
        return new ArrayList<>(result);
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
