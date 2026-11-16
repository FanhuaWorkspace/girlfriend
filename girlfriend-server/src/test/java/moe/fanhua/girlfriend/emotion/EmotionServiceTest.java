package moe.fanhua.girlfriend.emotion;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class EmotionServiceTest {

    private EmotionService service;

    @BeforeEach
    void setUp() {
        service = new EmotionService(mock(EmotionRepository.class));
        ReflectionTestUtils.setField(service, "enabled", true);
    }

    @Test
    void infersConcernedFromNegativeWords() {
        assertThat(service.infer("今天好累")).isEqualTo(Emotion.CONCERNED);
        assertThat(service.infer("压力有点大")).isEqualTo(Emotion.CONCERNED);
    }

    @Test
    void infersCheerfulFromPositiveWords() {
        assertThat(service.infer("哈哈今天搞定啦")).isEqualTo(Emotion.CHEERFUL);
    }

    @Test
    void infersCuriousFromQuestions() {
        assertThat(service.infer("为什么会这样")).isEqualTo(Emotion.CURIOUS);
    }

    @Test
    void infersCalmFromNightWords() {
        assertThat(service.infer("晚安，我先睡了")).isEqualTo(Emotion.CALM);
    }

    @Test
    void infersSupportiveFromHelpRequests() {
        assertThat(service.infer("这个怎么办，帮我看看")).isEqualTo(Emotion.SUPPORTIVE);
    }

    @Test
    void defaultsToNeutral() {
        assertThat(service.infer("嗯")).isEqualTo(Emotion.NEUTRAL);
        assertThat(service.infer(null)).isEqualTo(Emotion.NEUTRAL);
    }

    @Test
    void disabledServiceAlwaysReturnsNeutral() {
        ReflectionTestUtils.setField(service, "enabled", false);
        assertThat(service.update(1L, "今天好累")).isEqualTo(Emotion.NEUTRAL);
        assertThat(service.current(1L)).isEqualTo(Emotion.NEUTRAL);
    }
}
