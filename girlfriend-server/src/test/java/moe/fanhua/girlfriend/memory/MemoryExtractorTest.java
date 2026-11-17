package moe.fanhua.girlfriend.memory;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryExtractorTest {

    private final MemoryExtractor extractor = new MemoryExtractor();

    @Test
    void extractsPreference() {
        List<MemoryCandidate> c = extractor.extract("我比较喜欢用 Java 和 Spring Boot");
        assertThat(c).hasSize(1);
        assertThat(c.getFirst().type()).isEqualTo(MemoryType.PREFERENCE);
        assertThat(c.getFirst().importance()).isGreaterThan(0.6);
    }

    @Test
    void extractsEvent() {
        List<MemoryCandidate> c = extractor.extract("下周三要交报告，还没写完");
        assertThat(c).anyMatch(x -> x.type() == MemoryType.EVENT);
    }

    @Test
    void extractsExplicitRememberWithHighImportance() {
        List<MemoryCandidate> c = extractor.extract("记住我下个月要去出差");
        assertThat(c).hasSize(1);
        assertThat(c.getFirst().type()).isEqualTo(MemoryType.FACT);
        assertThat(c.getFirst().importance()).isEqualTo(0.9);
    }

    @Test
    void extractsFact() {
        List<MemoryCandidate> c = extractor.extract("我叫阿华，在做后端开发");
        assertThat(c).anyMatch(x -> x.type() == MemoryType.FACT);
    }

    @Test
    void extractsLearningStatement() {
        assertThat(extractor.extract("我最近在学 Rust，想做个 CLI 工具"))
                .anyMatch(x -> x.type() == MemoryType.FACT);
        assertThat(extractor.extract("我在写一个博客系统"))
                .anyMatch(x -> x.type() == MemoryType.FACT);
    }

    @Test
    void ignoresChitChat() {
        assertThat(extractor.extract("在吗")).isEmpty();
        assertThat(extractor.extract("哈哈哈哈")).isEmpty();
        assertThat(extractor.extract("")).isEmpty();
        assertThat(extractor.extract(null)).isEmpty();
    }

    @Test
    void extractsColloquialPreference() {
        assertThat(extractor.extract("我平时都用 Kotlin 写后端"))
                .anyMatch(c -> c.type() == MemoryType.PREFERENCE);
    }

    @Test
    void questionsAreNotExtracted() {
        assertThat(extractor.extract("我用什么语言写后端好")).isEmpty();
        assertThat(extractor.extract("我该用哪个框架？")).isEmpty();
    }

    @Test
    void explicitRememberStillWorksInQuestionForm() {
        assertThat(extractor.extract("记住我下周三要交报告了吗"))
                .anyMatch(c -> c.type() == MemoryType.FACT);
    }

    @Test
    void flagsSensitiveContent() {
        assertThat(extractor.isSensitive("我的手机号是 13800138000")).isTrue();
        assertThat(extractor.isSensitive("身份证 110101199001011234")).isTrue();
        assertThat(extractor.isSensitive("密码是 abc123")).isTrue();
        assertThat(extractor.isSensitive("我喜欢 Java")).isFalse();
    }

    @Test
    void sensitiveCandidateIsMarked() {
        List<MemoryCandidate> c = extractor.extract("记住我的手机号是 13800138000");
        assertThat(c).hasSize(1);
        assertThat(c.getFirst().sensitive()).isTrue();
    }
}
