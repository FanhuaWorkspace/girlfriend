package moe.fanhua.girlfriend.persona.schema;

import moe.fanhua.girlfriend.persona.PersonaConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SectionMapperTest {

    private final SectionMapper mapper = new SectionMapper(
            new SectionSchemaRegistry(new CharacterSchemaLoader()));

    private PersonaConfig base() {
        return new PersonaConfig("旧名字", "旧背景", List.of("旧1", "旧2", "旧3"), "旧风格",
                List.of("哼"), PersonaConfig.ReplyLength.MEDIUM, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("不说谎"));
    }

    private SectionMapper.SectionInput in(String key, String content) {
        return new SectionMapper.SectionInput(key, content);
    }

    @Test
    void mapsIdentityPersonalityAndCommunication() {
        PersonaConfig merged = mapper.map(base(), List.of(
                in("identity", "名字：陈思宁\n其他信息"),
                in("personality", "温柔、倔强、爱较真"),
                in("communication", "简短，偶尔省略号")));

        assertThat(merged.name()).isEqualTo("陈思宁");
        assertThat(merged.traits()).containsExactly("温柔", "倔强", "爱较真");
        assertThat(merged.languageStyle()).contains("省略号");
        assertThat(merged.background()).isEqualTo("旧背景");
    }

    @Test
    void mapsEnumParametersFromKeyValue() {
        PersonaConfig merged = mapper.map(base(), List.of(
                in("personality_parameters", "replyLength: LONG\nemojiLevel: HIGH\nproactiveness: ACTIVE")));

        assertThat(merged.replyLength()).isEqualTo(PersonaConfig.ReplyLength.LONG);
        assertThat(merged.emojiLevel()).isEqualTo(PersonaConfig.EmojiLevel.HIGH);
        assertThat(merged.proactiveness()).isEqualTo(PersonaConfig.Proactiveness.ACTIVE);
    }

    @Test
    void unknownSectionsDoNotBreakConfig() {
        PersonaConfig merged = mapper.map(base(), List.of(
                in("custom:秘密", "她怕黑")));

        assertThat(merged.name()).isEqualTo("旧名字");
        assertThat(merged.validate()).isEmpty();
    }

    @Test
    void mapsBibleStyleSectionsAndAggregates() {
        PersonaConfig merged = mapper.map(base(), List.of(
                in("identity", "- 中文姓名：陈思宁\n- 英文姓名：Claire Chen"),
                in("background", "南京，东南大学医学院，本科二年级。"),
                in("personality", "- 知性：喜欢理解事物背后的原理\n- 温和：表达通常克制\n- 敏感：注意到细微变化\n- 理性：倾向分析事实"),
                in("communication", "先观察再表达，句子偏短。")));

        assertThat(merged.name()).isEqualTo("陈思宁");
        assertThat(merged.traits()).containsExactly("知性", "温和", "敏感", "理性");
        assertThat(merged.background()).contains("东南大学");
        assertThat(merged.languageStyle()).contains("先观察");
    }

    @Test
    void prosePersonalityDoesNotBecomeTraits() {
        PersonaConfig merged = mapper.map(base(), List.of(
                in("personality", "陈思宁的核心气质是：\n\n**清冷文学型为主，日系温柔知性为辅，理性成熟作为补充。**\n\n她知性、安静、温和、细腻。"),
                in("personality", "- 知性：喜欢理解事物背后的原理。\n- 温和：表达通常克制。\n- 理性：倾向分析事实。\n- 细腻：对细节有感受力。")));

        assertThat(merged.traits()).containsExactly("知性", "温和", "理性", "细腻");
    }

    @Test
    void missingMappedFieldsKeepBaseValues() {
        PersonaConfig merged = mapper.map(base(), List.of(in("interests", "摄影")));

        assertThat(merged.name()).isEqualTo("旧名字");
        assertThat(merged.background()).isEqualTo("旧背景");
        assertThat(merged.traits()).containsExactly("旧1", "旧2", "旧3");
    }
}
