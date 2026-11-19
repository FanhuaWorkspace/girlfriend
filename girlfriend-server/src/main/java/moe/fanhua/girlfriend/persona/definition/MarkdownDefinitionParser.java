package moe.fanhua.girlfriend.persona.definition;

import java.util.ArrayList;
import java.util.List;

/**
 * Markdown 解析：按 # / ## / ### 标题切章节。
 *
 * 第一个标题之前的内容如果有，作为 custom（标题「概述」）保留。
 */
import org.springframework.stereotype.Component;

@Component
public class MarkdownDefinitionParser implements DefinitionParser {

    @Override
    public DefinitionFormat format() {
        return DefinitionFormat.MARKDOWN;
    }

    @Override
    public DefinitionSections.Parsed parse(String rawContent) {
        List<DefinitionSections.Section> sections = new ArrayList<>();
        String[] lines = rawContent.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);

        String currentTitle = null;
        StringBuilder buffer = new StringBuilder();
        int order = 0;

        boolean inFence = false;
        for (String line : lines) {
            String trimmedLine = line.strip();
            if (trimmedLine.startsWith("```") || trimmedLine.startsWith("~~~")) {
                inFence = !inFence;
                buffer.append(line).append('\n');
                continue;
            }
            // 代码块里的 # 不是标题
            String heading = inFence ? null : headingText(line);
            if (heading != null) {
                if (buffer.length() > 0 || currentTitle != null) {
                    sections.add(build(currentTitle, buffer.toString(), order++));
                }
                currentTitle = heading;
                buffer.setLength(0);
            } else {
                buffer.append(line).append('\n');
            }
        }
        if (buffer.length() > 0 || currentTitle != null) {
            sections.add(build(currentTitle, buffer.toString(), order));
        }

        // 兜底：整篇没有标题也不丢内容
        if (sections.isEmpty() && !rawContent.isBlank()) {
            sections.add(new DefinitionSections.Section("custom", "全文", rawContent.strip(), 0, false));
        }
        return new DefinitionSections.Parsed(sections);
    }

    /** @return 标题文字；不是标题行返回 null */
    private String headingText(String line) {
        // 行首有缩进 → 属于缩进代码块/嵌套内容，不是标题
        if (!line.isEmpty() && (line.charAt(0) == ' ' || line.charAt(0) == '\t')) {
            return null;
        }
        String trimmed = line.strip();
        if (!trimmed.startsWith("#")) {
            return null;
        }
        int level = 0;
        while (level < trimmed.length() && trimmed.charAt(level) == '#') {
            level++;
        }
        if (level > 3) {
            return null; // 4 级以下当正文
        }
        String text = trimmed.substring(level).strip();
        // 去掉标题尾部的 # 和常见装饰
        text = text.replaceAll("#+$", "").strip();
        return text.isEmpty() ? null : text;
    }

    private DefinitionSections.Section build(String title, String content, int order) {
        String effectiveTitle = title == null ? "概述" : title;
        String key = DefinitionSections.normalizeKey(effectiveTitle);
        boolean known = DefinitionSections.isRecognized(key);
        if (!known) {
            key = DefinitionSections.customKey(effectiveTitle);
        }
        return new DefinitionSections.Section(key, effectiveTitle, content.strip(), order, known);
    }
}
