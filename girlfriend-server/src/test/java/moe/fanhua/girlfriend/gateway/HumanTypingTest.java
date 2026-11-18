package moe.fanhua.girlfriend.gateway;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HumanTypingTest {

    @Test
    void delayGrowsWithLength() {
        long shortDelay = HumanTyping.computeDelay(5, 600, 35, 6000);
        long longDelay = HumanTyping.computeDelay(50, 600, 35, 6000);

        assertThat(shortDelay).isEqualTo(600 + 5 * 35);
        assertThat(longDelay).isGreaterThan(shortDelay);
    }

    @Test
    void delayIsCapped() {
        assertThat(HumanTyping.computeDelay(1000, 600, 35, 6000)).isEqualTo(6000);
    }

    @Test
    void emptyReplyStillCostsBaseDelay() {
        assertThat(HumanTyping.computeDelay(0, 600, 35, 6000)).isEqualTo(600);
        assertThat(HumanTyping.computeDelay(-5, 600, 35, 6000)).isEqualTo(600);
    }

    @Test
    void disabledDoesNothing() {
        HumanTyping typing = new HumanTyping(false, 600, 35, 6000, true);
        long started = System.currentTimeMillis();
        typing.simulate(null, null, "很长很长很长的一段回复".repeat(20));
        assertThat(System.currentTimeMillis() - started).isLessThan(200);
    }
}
