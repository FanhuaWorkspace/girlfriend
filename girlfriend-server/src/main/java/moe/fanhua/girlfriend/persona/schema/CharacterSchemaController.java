package moe.fanhua.girlfriend.persona.schema;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 schema 暴露给管理端：前端据此渲染章节，不再硬编码中文名。
 */
@RestController
@RequestMapping("/api/v1/character-framework")
public class CharacterSchemaController {

    private final SectionSchemaRegistry registry;

    public CharacterSchemaController(SectionSchemaRegistry registry) {
        this.registry = registry;
    }

    @GetMapping("/schema")
    public ApiResponse<Map<String, Object>> schema() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("version", registry.schema().version());
        List<Map<String, Object>> sections = new ArrayList<>();
        for (CharacterSchema.SectionType type : registry.sections()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", type.key());
            item.put("label", type.label());
            item.put("aliases", type.aliases());
            item.put("cardinality", type.multi() ? "multi" : "single");
            item.put("prompt", type.prompt().name().toLowerCase());
            item.put("budgetWeight", type.budgetWeight());
            item.put("dynamicKey", type.dynamicKey());
            if (type.maps()) {
                item.put("map", Map.of("target", type.map().target().name().toLowerCase(),
                        "extract", type.map().extract().name().toLowerCase().replace('_', '-')));
            }
            sections.add(item);
        }
        data.put("sections", sections);
        return ApiResponse.ok(data);
    }
}
