package moe.fanhua.girlfriend.persona.schema;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * schema 查询入口：标题归一化、章节类型、注入策略。
 */
@Component
public class SectionSchemaRegistry {

    private final CharacterSchema schema;
    private final Map<String, CharacterSchema.SectionType> byKey = new LinkedHashMap<>();
    private final Map<String, String> aliasIndex = new HashMap<>();

    public SectionSchemaRegistry(CharacterSchemaLoader loader) {
        this.schema = loader.load();
        for (CharacterSchema.SectionType type : schema.sections()) {
            byKey.put(type.key(), type);
            aliasIndex.put(token(type.key()), type.key());
            for (String alias : type.aliases()) {
                aliasIndex.putIfAbsent(token(alias), type.key());
            }
        }
    }

    public CharacterSchema schema() {
        return schema;
    }

    public List<CharacterSchema.SectionType> sections() {
        return schema.sections();
    }

    public Set<String> knownKeys() {
        return new TreeSet<>(byKey.keySet());
    }

    public Optional<CharacterSchema.SectionType> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        CharacterSchema.SectionType direct = byKey.get(key);
        if (direct != null) {
            return Optional.of(direct);
        }
        if (key.startsWith("custom:")) {
            return Optional.ofNullable(byKey.get("custom"));
        }
        return Optional.empty();
    }

    /** 标题 → 标准 key；未识别返回 null。 */
    public String resolveKey(String title) {
        if (title == null) {
            return null;
        }
        String stripped = stripNumbering(title.trim());
        for (String part : stripped.split("[｜|]")) {
            String token = token(part);
            if (token.isEmpty()) {
                continue;
            }
            String key = aliasIndex.get(token);
            if (key != null) {
                return key;
            }
        }
        return null;
    }

    public CharacterSchema.PromptPolicy policy(String key) {
        return byKey(key)
                .map(CharacterSchema.SectionType::prompt)
                .orElse(CharacterSchema.PromptPolicy.SUPPLEMENT);
    }

    public boolean isCore(String key) {
        return policy(key) == CharacterSchema.PromptPolicy.CORE;
    }

    public boolean isInjectable(String key) {
        return policy(key) == CharacterSchema.PromptPolicy.SUPPLEMENT;
    }

    private static String stripNumbering(String title) {
        return title.replaceAll("^[\\s(（]*[0-9]+([.．][0-9]+)*[\\s.、,，)）:：]*", "").trim();
    }

    private static String token(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u4e00-\\u9fff]", "");
    }
}
