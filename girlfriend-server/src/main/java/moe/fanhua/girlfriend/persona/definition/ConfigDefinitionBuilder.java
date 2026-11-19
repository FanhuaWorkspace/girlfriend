package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.persona.PersonaConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 PersonaConfig JSON 表达成定义章节（用于回填与"手工编辑同步"）。
 */
public final class ConfigDefinitionBuilder {

    private ConfigDefinitionBuilder() {
    }

    public static List<DefinitionSections.Section> fromConfig(String rawConfig) {
        List<DefinitionSections.Section> sections = new ArrayList<>();
        PersonaConfig config;
        try {
            config = JsonCodec.read(rawConfig, PersonaConfig.class);
        } catch (RuntimeException ex) {
            sections.add(new DefinitionSections.Section("custom", "原始配置", rawConfig, 0, false));
            return sections;
        }
        int order = 0;
        if (config.name() != null) {
            sections.add(new DefinitionSections.Section("identity", "基础身份",
                    "名字：" + config.name(), order++, true));
        }
        if (config.traits() != null && !config.traits().isEmpty()) {
            sections.add(new DefinitionSections.Section("personality", "人格特征",
                    String.join("、", config.traits()), order++, true));
        }
        if (config.background() != null) {
            sections.add(new DefinitionSections.Section("background", "个人背景", config.background(), order++, true));
        }
        if (config.languageStyle() != null) {
            sections.add(new DefinitionSections.Section("communication", "表达方式",
                    config.languageStyle(), order++, true));
        }
        StringBuilder params = new StringBuilder();
        params.append("replyLength: ").append(config.replyLength()).append('\n');
        params.append("emojiLevel: ").append(config.emojiLevel()).append('\n');
        params.append("proactiveness: ").append(config.proactiveness());
        sections.add(new DefinitionSections.Section("personality_parameters", "人格参数",
                params.toString(), order, true));
        return sections;
    }

    public static String normalizedJson(List<DefinitionSections.Section> sections) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (DefinitionSections.Section s : sections) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", s.key());
            item.put("title", s.title());
            item.put("order", s.order());
            item.put("known", s.known());
            item.put("content", s.content());
            list.add(item);
        }
        return JsonCodec.write(Map.of("sections", list));
    }
}
