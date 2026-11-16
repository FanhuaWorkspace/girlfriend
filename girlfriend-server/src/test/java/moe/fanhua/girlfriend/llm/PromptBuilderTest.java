package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.emotion.Emotion;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PromptBuilderTest {

    private final PromptBuilder builder = new PromptBuilder();

    private PersonaConfig persona() {
        return new PersonaConfig(
                "小满", "温和的聊天对象", List.of("温和", "好奇", "有边界感"),
                "口语化，短句", List.of("嗯……"),
                PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("不假装有现实身体"));
    }

    @Test
    void buildsLayeredPromptInOrder() {
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), "之前聊过项目进度", List.of("用户偏好 Java"), List.of(), "今天好累", Emotion.CONCERNED, true));

        assertThat(prompt.getFirst().role()).isEqualTo("system");
        assertThat(prompt.getFirst().content()).contains("小满");
        assertThat(prompt.getLast().role()).isEqualTo("user");
        assertThat(prompt.getLast().content()).isEqualTo("今天好累");
        assertThat(prompt).anyMatch(m -> m.content().contains("用户偏好 Java"));
        assertThat(prompt).anyMatch(m -> m.content().contains("之前聊过项目进度"));
        assertThat(prompt).anyMatch(m -> m.content().contains("担心"));
    }

    @Test
    void emotionBlockOmittedWhenDisabled() {
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), List.of(), "在吗", Emotion.CONCERNED, false));

        assertThat(prompt).noneMatch(m -> m.content().contains("【当前情绪】"));
    }

    @Test
    void memoryBlockOmittedWhenNoMemories() {
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), List.of(), "在吗", Emotion.NEUTRAL, true));

        assertThat(prompt).noneMatch(m -> m.content().contains("【背景信息】"));
    }

    @Test
    void boundariesAlwaysPresent() {
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), List.of(), "你是谁", Emotion.NEUTRAL, true));

        assertThat(prompt).anyMatch(m -> m.content().contains("不假装有现实身体"));
        assertThat(prompt).anyMatch(m -> m.content().contains("如实说明"));
    }

    @Test
    void recentMessagesKeptInOrderBeforeCurrentUserMessage() {
        List<LlmMessage> recent = List.of(LlmMessage.user("早"), LlmMessage.assistant("早呀"));
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), recent, "在干嘛", Emotion.NEUTRAL, true));

        int userIdx = prompt.size() - 3;
        int assistantIdx = prompt.size() - 2;
        assertThat(prompt.get(assistantIdx).content()).isEqualTo("早呀");
        assertThat(prompt.get(userIdx).content()).isEqualTo("早");
    }
}
