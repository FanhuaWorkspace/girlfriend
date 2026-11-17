package moe.fanhua.girlfriend.memory;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemoryRetrieverTest {

    private final MemoryRepository repository = mock(MemoryRepository.class);
    private final MemoryRetriever retriever = new MemoryRetriever(repository);

    private MemoryEntity active(String content) {
        MemoryEntity e = MemoryEntity.candidate("pid-" + content.hashCode(), 1L, 1L,
                MemoryType.PREFERENCE, content, 0.8, 0.7, false, null);
        e.approve(null, null);
        return e;
    }

    private void pool(MemoryEntity... items) {
        when(repository.findTop200ByUserIdAndStatusAndEnabledTrueOrderByUpdatedAtDesc(anyLong(), anyString()))
                .thenReturn(List.of(items));
    }

    @Test
    void returnsMemoryMatchingQuery() {
        pool(active("用户偏好 Java 与 Spring Boot"));
        List<String> result = retriever.retrieve(1L, "我用什么语言比较好", 5);
        assertThat(result).contains("用户偏好 Java 与 Spring Boot");
    }

    @Test
    void deletedMemoryIsNeverRetrieved() {
        MemoryEntity m = active("用户偏好 Java");
        m.delete();
        pool(m);

        assertThat(retriever.retrieve(1L, "我用什么语言", 5)).isEmpty();
    }

    @Test
    void disabledMemoryIsNeverRetrieved() {
        MemoryEntity m = active("用户偏好 Java");
        m.disable();
        pool(m);

        assertThat(retriever.retrieve(1L, "我用什么语言", 5)).isEmpty();
    }

    @Test
    void sensitiveMemoryIsNeverInjected() {
        MemoryEntity m = MemoryEntity.candidate("pid-s", 1L, 1L, MemoryType.FACT,
                "用户手机号 13800138000", 0.9, 0.8, true, null);
        m.approve(null, null);
        pool(m);

        assertThat(retriever.retrieve(1L, "我手机号多少", 5)).isEmpty();
    }

    @Test
    void expiredMemoryIsNeverRetrieved() {
        MemoryEntity m = active("明天要交报告");
        m.setExpiresAt(Instant.now().minusSeconds(3600));
        pool(m);

        assertThat(retriever.retrieve(1L, "报告", 5)).isEmpty();
    }

    @Test
    void nullUserReturnsEmpty() {
        assertThat(retriever.retrieve(null, "任意", 5)).isEmpty();
    }

    @Test
    void keywordScoreIsZeroForUnrelatedText() {
        assertThat(retriever.keywordScore("天气怎么样", "用户偏好 Java")).isZero();
    }

    @Test
    void keywordScoreIsPositiveForOverlap() {
        assertThat(retriever.keywordScore("我喜欢 Java", "用户偏好 Java")).isGreaterThan(0);
    }
}
