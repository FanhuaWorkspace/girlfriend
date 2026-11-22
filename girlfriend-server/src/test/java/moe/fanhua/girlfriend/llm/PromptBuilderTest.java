package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.emotion.Emotion;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.definition.CharacterDefinitionProvider;
import moe.fanhua.girlfriend.persona.definition.CharacterDefinitionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PromptBuilderTest {

    /** 默认关闭定义注入，保证原有分层断言不受影响 */
    private final PromptBuilder builder = new PromptBuilder(null, false, 0, null);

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
                persona(), "之前聊过项目进度", List.of("用户偏好 Java"), List.of(), "今天好累",
                Emotion.CONCERNED, true, null));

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
                persona(), null, List.of(), List.of(), "在吗", Emotion.CONCERNED, false, null));

        assertThat(prompt).noneMatch(m -> m.content().contains("【当前情绪】"));
    }

    @Test
    void memoryBlockOmittedWhenNoMemories() {
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), List.of(), "在吗", Emotion.NEUTRAL, true, null));

        assertThat(prompt).noneMatch(m -> m.content().contains("【背景信息】"));
    }

    @Test
    void boundariesAlwaysPresent() {
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), List.of(), "你是谁", Emotion.NEUTRAL, true, null));

        assertThat(prompt).anyMatch(m -> m.content().contains("不假装有现实身体"));
        assertThat(prompt).anyMatch(m -> m.content().contains("如实说明"));
    }

    @Test
    void recentMessagesKeptInOrderBeforeCurrentUserMessage() {
        List<LlmMessage> recent = List.of(LlmMessage.user("早"), LlmMessage.assistant("早呀"));
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), recent, "在干嘛", Emotion.NEUTRAL, true, null));

        int userIdx = prompt.size() - 3;
        int assistantIdx = prompt.size() - 2;
        assertThat(prompt.get(assistantIdx).content()).isEqualTo("早呀");
        assertThat(prompt.get(userIdx).content()).isEqualTo("早");
    }

    // ---------------------------------------------------------------- 定义注入

    @SuppressWarnings("unchecked")
    private PromptBuilder builderWithDefinition(CharacterDefinitionService.VersionDetail detail, int maxChars) {
        ObjectProvider<CharacterDefinitionProvider> provider = mock(ObjectProvider.class);
        CharacterDefinitionProvider definitionProvider = mock(CharacterDefinitionProvider.class);
        when(provider.getIfAvailable()).thenReturn(definitionProvider);
        when(definitionProvider.current("persona-1")).thenReturn(Optional.of(detail));
        return new PromptBuilder(provider, true, maxChars, null);
    }

    private CharacterDefinitionService.VersionDetail detail(List<CharacterDefinitionService.SectionView> sections) {
        Instant now = Instant.now();
        return new CharacterDefinitionService.VersionDetail("v1", 3, "MARKDOWN", "ACTIVE", "hash", null,
                now, now, "# raw", sections);
    }

    @Test
    void injectsNonCoreSectionsAndSkipsCoreOnes() {
        PromptBuilder withDefinition = builderWithDefinition(detail(List.of(
                new CharacterDefinitionService.SectionView("identity", "身份", "名字：小满", 0, true),
                new CharacterDefinitionService.SectionView("interests", "兴趣爱好", "摄影、徒步", 1, true),
                new CharacterDefinitionService.SectionView("custom:秘密设定", "秘密设定", "她怕黑", 2, false))), 1200);

        List<LlmMessage> prompt = withDefinition.build(new PromptInput(
                persona(), null, List.of(), List.of(), "在吗", Emotion.NEUTRAL, true, "persona-1"));

        String definitionBlock = prompt.stream()
                .filter(m -> m.content().contains("【角色补充设定】"))
                .map(LlmMessage::content)
                .findFirst().orElseThrow();
        assertThat(definitionBlock).contains("摄影、徒步").contains("她怕黑").contains("定义 v3");
        // 核心章节不重复注入
        assertThat(definitionBlock).doesNotContain("名字：小满");
    }

    @Test
    void definitionBlockOmittedWhenDisabled() {
        List<LlmMessage> prompt = builder.build(new PromptInput(
                persona(), null, List.of(), List.of(), "在吗", Emotion.NEUTRAL, true, "persona-1"));

        assertThat(prompt).noneMatch(m -> m.content().contains("【角色补充设定】"));
    }

    @Test
    void definitionBlockRespectsBudget() {
        PromptBuilder withDefinition = builderWithDefinition(detail(List.of(
                new CharacterDefinitionService.SectionView("interests", "兴趣爱好", "x".repeat(300), 0, true),
                new CharacterDefinitionService.SectionView("values", "价值观", "y".repeat(300), 1, true))), 200);

        List<LlmMessage> prompt = withDefinition.build(new PromptInput(
                persona(), null, List.of(), List.of(), "在吗", Emotion.NEUTRAL, true, "persona-1"));

        String definitionBlock = prompt.stream()
                .filter(m -> m.content().contains("【角色补充设定】"))
                .map(LlmMessage::content)
                .findFirst().orElse("");
        assertThat(definitionBlock.length()).isLessThan(400);
    }
}
