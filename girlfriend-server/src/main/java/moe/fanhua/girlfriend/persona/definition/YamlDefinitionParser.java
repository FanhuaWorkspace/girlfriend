package moe.fanhua.girlfriend.persona.definition;

import org.yaml.snakeyaml.Yaml;

import java.util.Map;

/**
 * YAML 角色定义：顶层映射，键为章节名。
 */
import org.springframework.stereotype.Component;

@Component
public class YamlDefinitionParser extends StructuredDefinitionParser {

    @Override
    public DefinitionFormat format() {
        return DefinitionFormat.YAML;
    }

    @Override
    public DefinitionSections.Parsed parse(String rawContent) {
        Object loaded;
        try {
            loaded = new Yaml().load(rawContent);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("YAML 解析失败：" + ex.getMessage());
        }
        if (loaded == null) {
            return new DefinitionSections.Parsed(java.util.List.of());
        }
        if (!(loaded instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("YAML 顶层必须是映射（key: value）");
        }
        return fromMap(map);
    }
}
