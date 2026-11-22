package moe.fanhua.girlfriend.persona.schema;

import java.util.List;

/**
 * 角色定义 schema：章节类型、别名、映射与注入策略的声明式描述。
 */
public record CharacterSchema(int version, List<SectionType> sections) {

    /** 注入策略 */
    public enum PromptPolicy {
        /** 已进入 PersonaConfig，不再注入 */
        CORE,
        /** 拼进角色补充设定 */
        SUPPLEMENT,
        /** 永不注入 */
        NEVER
    }

    /** 映射目标（PersonaConfig 字段） */
    public enum MapTarget {
        NAME, TRAITS, BACKGROUND, LANGUAGE_STYLE, REPLY_LENGTH, EMOJI_LEVEL, PROACTIVENESS, BOUNDARIES
    }

    /** 抽取方式 */
    public enum Extract {
        NAME_LINE, BULLET_HEAD, JOIN, KV_ENUM, TEXT
    }

    public record MapRule(MapTarget target, Extract extract) {
    }

    public record SectionType(String key, String label, List<String> aliases,
                              boolean multi, PromptPolicy prompt, MapRule map,
                              double budgetWeight, boolean dynamicKey) {

        public boolean maps() {
            return map != null;
        }
    }
}
