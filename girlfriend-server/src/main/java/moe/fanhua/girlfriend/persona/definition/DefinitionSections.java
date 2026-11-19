package moe.fanhua.girlfriend.persona.definition;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 章节解析与归一化。
 *
 * 已知章节按指南 §6 归类；未知标题一律保留为 custom 章节。
 */
public final class DefinitionSections {

    /** 指南 §6 的标准分类 */
    public static final Map<String, String> KNOWN = Map.ofEntries(
            Map.entry("identity", "基础身份"),
            Map.entry("personality", "人格特征"),
            Map.entry("personality_parameters", "人格参数"),
            Map.entry("background", "个人背景"),
            Map.entry("interests", "兴趣爱好"),
            Map.entry("appearance", "外貌与视觉设定"),
            Map.entry("communication", "表达方式"),
            Map.entry("social", "社交与人际关系"),
            Map.entry("values", "价值观"),
            Map.entry("autonomy", "自主发挥规则"),
            Map.entry("consistency", "人格一致性规则"),
            Map.entry("custom", "自定义章节"));

    /** 中文标题 → 标准 key，便于直接吃中文角色档案 */
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("身份", "identity"),
            Map.entry("基础身份", "identity"),
            Map.entry("人格", "personality"),
            Map.entry("性格", "personality"),
            Map.entry("人格特征", "personality"),
            Map.entry("人格参数", "personality_parameters"),
            Map.entry("背景", "background"),
            Map.entry("个人背景", "background"),
            Map.entry("经历", "background"),
            Map.entry("兴趣", "interests"),
            Map.entry("爱好", "interests"),
            Map.entry("兴趣爱好", "interests"),
            Map.entry("外貌", "appearance"),
            Map.entry("外观", "appearance"),
            Map.entry("表达", "communication"),
            Map.entry("表达方式", "communication"),
            Map.entry("说话方式", "communication"),
            Map.entry("社交", "social"),
            Map.entry("人际关系", "social"),
            Map.entry("社交与人际关系", "social"),
            Map.entry("价值观", "values"),
            Map.entry("自主发挥", "autonomy"),
            Map.entry("自主发挥规则", "autonomy"),
            Map.entry("一致性", "consistency"),
            Map.entry("人格一致性规则", "consistency"));

    private DefinitionSections() {
    }

    public static Set<String> knownKeys() {
        return KNOWN.keySet();
    }

    /**
     * 未识别章节的唯一 key：custom:<标题>。
     * 这样多个自定义章节不会塌缩成同一个 key，可逐条读取。
     */
    public static String customKey(String title) {
        String cleaned = title == null ? "" : title.trim().replaceAll("[\\s#*:：]+", "_");
        if (cleaned.isEmpty()) {
            cleaned = "untitled";
        }
        if (cleaned.length() > 48) {
            cleaned = cleaned.substring(0, 48);
        }
        return "custom:" + cleaned;
    }
    /**
     * 是否是真正被识别的标准章节。
     * 注意：custom 是「未识别内容」的容器，不算识别成功。
     */
    public static boolean isRecognized(String key) {
        return key != null && KNOWN.containsKey(key) && !"custom".equals(key);
    }

    /** 把任意标题归一化成标准 key；不认识的归到 custom 并保留原标题。 */
    public static String normalizeKey(String title) {
        if (title == null) {
            return "custom";
        }
        String cleaned = title.trim().toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[#*:：\\s]", "");
        if (KNOWN.containsKey(cleaned)) {
            return cleaned;
        }
        String alias = ALIASES.get(cleaned);
        if (alias != null) {
            return alias;
        }
        return "custom";
    }

    /** 章节 DTO */
    public record Section(String key, String title, String content, int order, boolean known) {
    }

    /** 解析结果 */
    public record Parsed(List<Section> sections) {
    }
}
