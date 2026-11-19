package moe.fanhua.girlfriend.persona.definition;

/**
 * 角色定义解析器。
 */
public interface DefinitionParser {

    DefinitionFormat format();

    /** 解析原文为章节列表；解析失败应抛出 IllegalArgumentException。 */
    DefinitionSections.Parsed parse(String rawContent);
}
