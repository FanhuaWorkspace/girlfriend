package moe.fanhua.girlfriend.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 内存网关：不接真实 QQ，用于本地开发与自动化测试。
 * 记录所有已发送消息，便于断言。
 */
@Component
@ConditionalOnProperty(name = "app.gateway.type", havingValue = "mock", matchIfMissing = true)
public class MockMessagingGateway implements MessagingGateway {

    private static final Logger log = LoggerFactory.getLogger(MockMessagingGateway.class);

    private final List<OutboundMessage> sent = new CopyOnWriteArrayList<>();
    private Instant lastEventAt;

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public SendResult send(OutboundMessage message) {
        sent.add(message);
        log.info("mock gateway sent to={} length={}", message.recipientId(), message.text().length());
        return SendResult.ok();
    }

    @Override
    public GatewayStatus status() {
        return new GatewayStatus("mock", true, "mock-self", lastEventAt, "in-memory gateway");
    }

    public void markEvent() {
        this.lastEventAt = Instant.now();
    }

    public List<OutboundMessage> sentMessages() {
        return List.copyOf(sent);
    }

    public void clear() {
        sent.clear();
    }
}
