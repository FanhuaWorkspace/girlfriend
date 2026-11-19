package moe.fanhua.girlfriend.persona.definition;

import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 按格式取解析器。
 */
@Component
public class DefinitionParserRegistry {

    private final Map<DefinitionFormat, DefinitionParser> parsers = new EnumMap<>(DefinitionFormat.class);

    public DefinitionParserRegistry(List<DefinitionParser> all) {
        for (DefinitionParser parser : all) {
            parsers.put(parser.format(), parser);
        }
    }

    public DefinitionParser get(DefinitionFormat format) {
        DefinitionParser parser = parsers.get(format);
        if (parser == null) {
            throw new IllegalArgumentException("没有可用的解析器：" + format);
        }
        return parser;
    }

    public DefinitionSections.Parsed parse(DefinitionFormat format, String rawContent) {
        return get(format).parse(rawContent);
    }
}
