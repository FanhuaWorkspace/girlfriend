package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.persona.PersonaConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DefinitionNormalizerTest {

    private PersonaConfig base() {
        return new PersonaConfig("旧名字", "旧背景", List.of("旧1", "旧2", "旧3"), "旧风格",
                List.of("哼"), PersonaConfig.ReplyLength.MEDIUM, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("不说谎"));
    }

    @Test
    void mergesIdentityPersonalityAndCommunication() {
        List<DefinitionSections.Section> sections = List.of(
                new DefinitionSections.Section("identity", "身份", "名字：陈思宁\n其他信息", 0, true),
                new DefinitionSections.Section("personality", "人格", "温柔、倔强、爱较真", 1, true),
                new DefinitionSections.Section("communication", "表达", "简短，偶尔省略号", 2, true));

        PersonaConfig merged = DefinitionNormalizer.merge(base(), sections);

        assertThat(merged.name()).isEqualTo("陈思宁");
        assertThat(merged.traits()).containsExactly("温柔", "倔强", "爱较真");
        assertThat(merged.languageStyle()).contains("省略号");
        assertThat(merged.background()).isEqualTo("旧背景"); // 没有 background 章节 → 保留原值
    }

    @Test
    void mergesPersonalityParameters() {
        List<DefinitionSections.Section> sections = List.of(
                new DefinitionSections.Section("personality_parameters", "参数",
                        "replyLength: LONG\nemojiLevel: HIGH\nproactiveness: ACTIVE", 0, true));

        PersonaConfig merged = DefinitionNormalizer.merge(base(), sections);

        assertThat(merged.replyLength()).isEqualTo(PersonaConfig.ReplyLength.LONG);
        assertThat(merged.emojiLevel()).isEqualTo(PersonaConfig.EmojiLevel.HIGH);
        assertThat(merged.proactiveness()).isEqualTo(PersonaConfig.Proactiveness.ACTIVE);
    }

    @Test
    void unknownSectionsDoNotBreakConfig() {
        List<DefinitionSections.Section> sections = List.of(
                new DefinitionSections.Section("custom", "秘密", "她怕黑", 0, false));

        PersonaConfig merged = DefinitionNormalizer.merge(base(), sections);

        assertThat(merged.name()).isEqualTo("旧名字");
        assertThat(merged.validate()).isEmpty();
    }
}
