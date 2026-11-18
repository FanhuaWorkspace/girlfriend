package moe.fanhua.girlfriend.gateway;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HumanTypingTest {

    @Test
    void delayGrowsWithLength() {
        long shortDelay = HumanTyping.computeDelay(5, 0, 800, 500, 400, 20000);
        long longDelay = HumanTyping.computeDelay(50, 0, 800, 500, 400, 20000);

        assertThat(shortDelay).isEqualTo(800 + 5 * 500);
        assertThat(longDelay).isGreaterThan(shortDelay);
    }

    @Test
    void punctuationAddsPauses() {
        String plain = "你好今天在忙吗";
        String punctuated = "你好，今天在忙吗？";

        assertThat(HumanTyping.countPauses(plain)).isZero();
        assertThat(HumanTyping.countPauses(punctuated)).isEqualTo(2);
        assertThat(HumanTyping.computeDelay(punctuated.length(), 2, 800, 500, 400, 20000))
                .isGreaterThan(HumanTyping.computeDelay(plain.length(), 0, 800, 500, 400, 20000));
    }

    @Test
    void delayIsCapped() {
        assertThat(HumanTyping.computeDelay(1000, 10, 800, 500, 400, 20000)).isEqualTo(20000);
    }

    @Test
    void jitterStaysWithinBounds() {
        HumanTyping typing = new HumanTyping(true, 1000, 500, 0, 0.3, 60000, false, 60000);
        for (int i = 0; i < 50; i++) {
            long delay = typing.delayMillis("你好呀"); // 1000 + 3*500 = 2500
            assertThat(delay).isBetween(1750L, 3250L);
        }
    }

    @Test
    void disabledDoesNothing() {
        HumanTyping typing = new HumanTyping(false, 5000, 5000, 0, 0, 20000, true, 20000);
        long started = System.currentTimeMillis();
        typing.simulate(null, null, "很长很长很长的一段回复".repeat(20));
        assertThat(System.currentTimeMillis() - started).isLessThan(200);
    }
}

