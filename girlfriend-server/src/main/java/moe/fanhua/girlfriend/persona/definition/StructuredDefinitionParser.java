package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.json.JsonCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 结构化定义（JSON / YAML）的公共逻辑：顶层键即章节。
 */
abstract class StructuredDefinitionParser implements DefinitionParser {

    @SuppressWarnings("unchecked")
    DefinitionSections.Parsed fromMap(Map<?, ?> root) {
        List<DefinitionSections.Section> sections = new ArrayList<>();
        int order = 0;
        if (root == null || root.isEmpty()) {
            return new DefinitionSections.Parsed(sections);
        }
        for (Map.Entry<?, ?> entry : root.entrySet()) {
            String title = String.valueOf(entry.getKey());
            String key = DefinitionSections.normalizeKey(title);
            String content = render(entry.getValue());
            boolean known = DefinitionSections.isRecognized(key);
            if (!known) {
                key = DefinitionSections.customKey(title);
            }
            sections.add(new DefinitionSections.Section(key, title, content, order++, known));
        }
        return new DefinitionSections.Parsed(sections);
    }

    private String render(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String s) {
            return s.strip();
        }
        if (value instanceof List<?> list) {
            StringBuilder sb = new StringBuilder();
            for (Object item : list) {
                sb.append("- ").append(item instanceof String s ? s : JsonCodec.write(item)).append('\n');
            }
            return sb.toString().strip();
        }
        if (value instanceof Map<?, ?> map) {
            return JsonCodec.write(map);
        }
        return String.valueOf(value);
    }
}
