package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.json.JsonCodec;

import java.util.Map;

/**
 * JSON 角色定义：顶层对象，键为章节名。
 */
import org.springframework.stereotype.Component;

@Component
public class JsonDefinitionParser extends StructuredDefinitionParser {

    @Override
    public DefinitionFormat format() {
        return DefinitionFormat.JSON;
    }

    @Override
    public DefinitionSections.Parsed parse(String rawContent) {
        Map<?, ?> root;
        try {
            root = JsonCodec.read(rawContent, Map.class);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("JSON 解析失败：" + ex.getMessage());
        }
        return fromMap(root);
    }
}
