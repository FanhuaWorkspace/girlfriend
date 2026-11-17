package moe.fanhua.girlfriend.gateway;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MockMessagingGatewayTest {

    private final MockMessagingGateway gateway = new MockMessagingGateway();

    @Test
    void recordsSentMessages() {
        SendResult result = gateway.send(new OutboundMessage("QQ", "2142954009", "在的"));

        assertThat(result.success()).isTrue();
        assertThat(gateway.sentMessages()).containsExactly(
                new OutboundMessage("QQ", "2142954009", "在的"));
    }

    @Test
    void statusIsConnected() {
        assertThat(gateway.status().connected()).isTrue();
        assertThat(gateway.status().type()).isEqualTo("mock");
    }

    @Test
    void clearRemovesHistory() {
        gateway.send(new OutboundMessage("QQ", "1", "x"));
        gateway.clear();
        assertThat(gateway.sentMessages()).isEmpty();
    }
}
