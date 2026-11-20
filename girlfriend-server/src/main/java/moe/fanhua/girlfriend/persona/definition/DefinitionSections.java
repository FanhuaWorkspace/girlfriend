package moe.fanhua.girlfriend.persona.definition;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 章节解析与归一化。
 *
 * 已知章节按指南 §6 归类；未知标题一律保留为 custom 章节（key = custom:标题）。
 * v1.1：支持「编号 + 英文｜中文」形式的标题（如 `1. Identity｜基本身份`、`2.2 人格特征`）。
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

    /** 中英文章节名 → 标准 key */
    private static final Map<String, String> ALIASES = new java.util.HashMap<>();

    static {
        alias("identity", "身份", "基础身份", "姓名", "中文姓名", "中文名", "本名", "全名", "名字");
        alias("personality", "人格", "性格", "人格特征", "核心人格", "人格设定", "性格特征");
        alias("personality_parameters", "人格参数", "bigfive", "bigfive人格参数", "大五人格",
                "openness", "开放性", "conscientiousness", "尽责性", "extraversion", "外向性",
                "agreeableness", "宜人性", "neuroticism", "神经质");
        alias("background", "背景", "个人背景", "基本背景", "家庭背景", "经历", "生活背景", "成长经历");
        alias("interests", "兴趣", "爱好", "兴趣爱好", "兴趣与爱好",
                "医学与科学", "人工智能与计算机", "文学与艺术", "音乐", "自然与季节");
        alias("appearance", "外貌", "外观", "外貌设定", "形象", "整体形象",
                "头发", "眼睛与面部", "服装", "鞋履与配饰");
        alias("communication", "表达", "表达方式", "说话方式", "沟通", "表达与沟通",
                "表达风格", "语言习惯", "对话行为");
        alias("social", "社交", "人际关系", "社交与人际关系");
        alias("values", "价值观", "价值观与原则", "原则");
        alias("autonomy", "自主发挥", "自主发挥规则", "自主性", "自主",
                "模型自主补全规则", "模型自主性", "自由发挥");
        alias("consistency", "一致性", "人格一致性规则", "人物一致性", "设定一致性");
    }

    private static void alias(String key, String... names) {
        for (String name : names) {
            ALIASES.put(name, key);
        }
    }

    private DefinitionSections() {
    }

    public static Set<String> knownKeys() {
        return KNOWN.keySet();
    }

    /**
     * 是否是真正被识别的标准章节。
     * 注意：custom 是「未识别内容」的容器，不算识别成功。
     */
    public static boolean isRecognized(String key) {
        return key != null && KNOWN.containsKey(key) && !"custom".equals(key);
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

    /** 把任意标题归一化成标准 key；不认识的归到 custom 并保留原标题。 */
    public static String normalizeKey(String title) {
        if (title == null) {
            return "custom";
        }
        String stripped = stripNumbering(title.trim());
        // `1. Identity｜基本身份` → 英文与中文分别尝试
        for (String part : stripped.split("[｜|]")) {
            String token = token(part);
            if (token.isEmpty()) {
                continue;
            }
            if (KNOWN.containsKey(token)) {
                return token;
            }
            String alias = ALIASES.get(token);
            if (alias != null) {
                return alias;
            }
        }
        return "custom";
    }

    /** 去掉 `1.` / `1.1` / `12、` / `(3)` 之类的编号前缀 */
    private static String stripNumbering(String title) {
        return title.replaceAll("^[\\s(（]*[0-9]+([.．][0-9]+)*[\\s.、,，)）:：]*", "").trim();
    }

    private static String token(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u4e00-\\u9fff]", "");
    }

    /** 章节 DTO */
    public record Section(String key, String title, String content, int order, boolean known) {
    }

    /** 解析结果 */
    public record Parsed(List<Section> sections) {
    }
}
