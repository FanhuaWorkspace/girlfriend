package moe.fanhua.girlfriend.persona.definition;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DefinitionParserTest {

    private final MarkdownDefinitionParser markdown = new MarkdownDefinitionParser();
    private final JsonDefinitionParser json = new JsonDefinitionParser();
    private final YamlDefinitionParser yaml = new YamlDefinitionParser();

    @Test
    void markdownSplitsByHeading() {
        String raw = """
                # 身份
                名字：陈思宁

                ## 人格特征
                温柔、倔强、爱较真

                ## 表达方式
                说话简短，偶尔用省略号
                """;

        DefinitionSections.Parsed parsed = markdown.parse(raw);

        assertThat(parsed.sections()).extracting(DefinitionSections.Section::key)
                .containsExactly("identity", "personality", "communication");
        assertThat(parsed.sections().get(1).content()).contains("温柔");
        assertThat(parsed.sections()).allMatch(DefinitionSections.Section::known);
    }

    @Test
    void markdownKeepsUnknownSections() {
        String raw = """
                # 秘密设定
                她其实怕黑
                """;

        DefinitionSections.Parsed parsed = markdown.parse(raw);

        assertThat(parsed.sections()).hasSize(1);
        assertThat(parsed.sections().getFirst().key()).startsWith("custom:");
        assertThat(parsed.sections().getFirst().known()).isFalse();
        assertThat(parsed.sections().getFirst().content()).contains("怕黑");
    }

    @Test
    void markdownKeepsPreambleWithoutHeading() {
        DefinitionSections.Parsed parsed = markdown.parse("没有标题的一段角色描述");

        assertThat(parsed.sections()).hasSize(1);
        assertThat(parsed.sections().getFirst().content()).contains("没有标题");
    }

    @Test
    void jsonMapsTopLevelKeys() {
        String raw = """
                {"identity": "名字：小满", "interests": ["看书", "听歌"], "unknown_key": {"a": 1}}
                """;

        DefinitionSections.Parsed parsed = json.parse(raw);

        assertThat(parsed.sections()).extracting(DefinitionSections.Section::key)
                .containsExactly("identity", "interests", "custom:unknown_key");
        assertThat(parsed.sections().get(1).content()).contains("看书");
    }

    @Test
    void invalidJsonIsRejected() {
        assertThatThrownBy(() -> json.parse("{not json"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("JSON");
    }

    @Test
    void yamlMapsTopLevelKeys() {
        String raw = """
                identity: 名字：阿华
                personality:
                  - 认真
                  - 话少
                """;

        DefinitionSections.Parsed parsed = yaml.parse(raw);

        assertThat(parsed.sections()).extracting(DefinitionSections.Section::key)
                .containsExactly("identity", "personality");
        assertThat(parsed.sections().get(1).content()).contains("认真");
    }

    @Test
    void yamlNonMapIsRejected() {
        assertThatThrownBy(() -> yaml.parse("- a\n- b"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("映射");
    }
    @Test
    void multipleCustomSectionsGetDistinctKeys() {
        String raw = """
                # 秘密设定
                怕黑

                # 隐藏偏好
                喜欢雨声

                # 语音习惯
                句尾拖音
                """;

        DefinitionSections.Parsed parsed = markdown.parse(raw);

        assertThat(parsed.sections()).extracting(DefinitionSections.Section::key)
                .containsExactly("custom:秘密设定", "custom:隐藏偏好", "custom:语音习惯");
        assertThat(parsed.sections()).allMatch(s -> !s.known());
    }

    @Test
    void indentedCodeBlockHeadingsAreNotSections() {
        String raw = "# 身份\n名字：小满\n\n    ## 缩进代码块里的标题\n    - 代码里的列表\n";
        DefinitionSections.Parsed parsed = markdown.parse(raw);

        assertThat(parsed.sections()).extracting(DefinitionSections.Section::key).containsExactly("identity");
        assertThat(parsed.sections().getFirst().content()).contains("## 缩进代码块里的标题");
    }

    @Test
    void fencedBlockKeepsContentAndSkipsHeadings() {
        String raw = "# 身份\n名字：小满\n\n```\n## 不应成为章节\n```\n";
        DefinitionSections.Parsed parsed = markdown.parse(raw);

        assertThat(parsed.sections()).extracting(DefinitionSections.Section::key).containsExactly("identity");
        assertThat(parsed.sections().getFirst().content()).contains("## 不应成为章节");
    }
}