package moe.fanhua.girlfriend.persona;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PersonaConfigTest {

    private PersonaConfig valid() {
        return new PersonaConfig(
                "小满",
                "一个温和的聊天对象",
                List.of("温和", "好奇", "有边界感"),
                "口语化，短句",
                List.of("嗯……"),
                PersonaConfig.ReplyLength.SHORT,
                PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL,
                List.of("不假装有现实身体"));
    }

    @Test
    void validConfigPasses() {
        assertThat(valid().validate()).isEmpty();
        assertThat(valid().isValid()).isTrue();
    }

    @Test
    void nameTooLongFails() {
        PersonaConfig c = new PersonaConfig("x".repeat(33), valid().background(), valid().traits(),
                valid().languageStyle(), valid().catchphrases(), valid().replyLength(),
                valid().emojiLevel(), valid().proactiveness(), valid().boundaries());
        assertThat(c.validate()).anyMatch(e -> e.contains("name"));
    }

    @Test
    void traitsMustBeThreeToEight() {
        PersonaConfig c = new PersonaConfig("小满", "背景", List.of("温和", "好奇"),
                "口语化", List.of(), PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("边界"));
        assertThat(c.validate()).anyMatch(e -> e.contains("traits"));
    }

    @Test
    void boundariesAreMandatory() {
        PersonaConfig c = new PersonaConfig("小满", "背景", List.of("a", "b", "c"),
                "口语化", List.of(), PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of());
        assertThat(c.validate()).anyMatch(e -> e.contains("boundaries"));
    }

    @Test
    void enumsAreMandatory() {
        PersonaConfig c = new PersonaConfig("小满", "背景", List.of("a", "b", "c"),
                "口语化", List.of(), null, null, null, List.of("边界"));
        assertThat(c.validate()).anyMatch(e -> e.contains("replyLength"));
    }
}
