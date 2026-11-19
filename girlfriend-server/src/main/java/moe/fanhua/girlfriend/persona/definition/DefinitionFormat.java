package moe.fanhua.girlfriend.persona.definition;

import java.util.Locale;

/**
 * 角色定义的输入格式。
 */
public enum DefinitionFormat {
    MARKDOWN, JSON, YAML;

    public static DefinitionFormat fromString(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("缺少格式");
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "MD", "MARKDOWN", "TEXT/MARKDOWN" -> MARKDOWN;
            case "JSON", "APPLICATION/JSON" -> JSON;
            case "YAML", "YML", "APPLICATION/YAML", "APPLICATION/X-YAML" -> YAML;
            default -> throw new IllegalArgumentException("不支持的格式：" + value);
        };
    }

    public static DefinitionFormat fromFilename(String filename) {
        if (filename == null || !filename.contains(".")) {
            throw new IllegalArgumentException("无法从文件名判断格式");
        }
        String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return switch (ext) {
            case "md", "markdown" -> MARKDOWN;
            case "json" -> JSON;
            case "yaml", "yml" -> YAML;
            default -> throw new IllegalArgumentException("不支持的文件扩展名：" + ext);
        };
    }
}
