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
    @Test
    void mapsBibleStyleSectionsAndAggregates() {
        List<DefinitionSections.Section> sections = List.of(
                new DefinitionSections.Section("identity", "1.1 姓名",
                        "- 中文姓名：陈思宁\n- 英文姓名：Claire Chen", 0, true),
                new DefinitionSections.Section("background", "1.2 基本背景",
                        "南京，东南大学医学院，本科二年级。", 1, true),
                new DefinitionSections.Section("personality", "2.2 人格特征",
                        "- 知性：喜欢理解事物背后的原理\n- 温和：表达通常克制\n- 敏感：注意到细微变化\n- 理性：倾向分析事实", 2, true),
                new DefinitionSections.Section("communication", "5.1 表达风格",
                        "先观察再表达，句子偏短。", 3, true));

        PersonaConfig merged = DefinitionNormalizer.merge(base(), sections);

        assertThat(merged.name()).isEqualTo("陈思宁");
        assertThat(merged.traits()).containsExactly("知性", "温和", "敏感", "理性");
        assertThat(merged.background()).contains("东南大学");
        assertThat(merged.languageStyle()).contains("先观察");
    }

    @Test
    void bibleHeadingKeysAreRecognized() {
        assertThat(DefinitionSections.normalizeKey("1. Identity｜基本身份")).isEqualTo("identity");
        assertThat(DefinitionSections.normalizeKey("2. Personality｜人格设定")).isEqualTo("personality");
        assertThat(DefinitionSections.normalizeKey("2.3 Big Five 人格参数")).isEqualTo("personality_parameters");
        assertThat(DefinitionSections.normalizeKey("3. Interests｜兴趣爱好")).isEqualTo("interests");
        assertThat(DefinitionSections.normalizeKey("4. Appearance｜外貌设定")).isEqualTo("appearance");
        assertThat(DefinitionSections.normalizeKey("5. Communication｜表达与沟通")).isEqualTo("communication");
        assertThat(DefinitionSections.normalizeKey("6. Values｜价值观与原则")).isEqualTo("values");
        assertThat(DefinitionSections.normalizeKey("7. Background & Daily Life｜生活背景")).isEqualTo("background");
        assertThat(DefinitionSections.normalizeKey("8. Autonomy｜自主性")).isEqualTo("autonomy");
        assertThat(DefinitionSections.normalizeKey("9. Character Consistency｜人物一致性")).isEqualTo("consistency");
        assertThat(DefinitionSections.normalizeKey("13. Definition Boundaries｜设定边界")).isEqualTo("custom");
        assertThat(DefinitionSections.normalizeKey("3.1 医学与科学")).isEqualTo("interests");
        assertThat(DefinitionSections.normalizeKey("4.2 头发")).isEqualTo("appearance");
        assertThat(DefinitionSections.normalizeKey("5.3 对话行为")).isEqualTo("communication");
    }
    @Test
    void prosePersonalitySectionDoesNotBecomeTraits() {
        List<DefinitionSections.Section> sections = List.of(
                new DefinitionSections.Section("personality", "2.1 核心人格",
                        "陈思宁的核心气质是：\n\n**清冷文学型为主，日系温柔知性为辅，理性成熟作为补充。**\n\n她知性、安静、温和、细腻。", 0, true),
                new DefinitionSections.Section("personality", "2.2 人格特征",
                        "- 知性：喜欢理解事物背后的原理。\n- 温和：表达通常克制。\n- 理性：倾向分析事实。\n- 细腻：对细节有感受力。", 1, true));

        PersonaConfig merged = DefinitionNormalizer.merge(base(), sections);

        assertThat(merged.traits()).containsExactly("知性", "温和", "理性", "细腻");
    }
}