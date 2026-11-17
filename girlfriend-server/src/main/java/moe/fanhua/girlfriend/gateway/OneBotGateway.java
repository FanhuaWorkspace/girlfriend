package moe.fanhua.girlfriend.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OneBot 11 网关：通过 HTTP 调用 NapCat 的 send_private_msg。
 */
@Component
@ConditionalOnProperty(name = "app.gateway.type", havingValue = "onebot")
public class OneBotGateway implements MessagingGateway {

    private static final Logger log = LoggerFactory.getLogger(OneBotGateway.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {
            };

    @Value("${app.gateway.onebot.base-url:http://napcat:3000}")
    private String baseUrl;

    @Value("${app.gateway.onebot.token:}")
    private String token;

    @Value("${app.gateway.onebot.self-id:}")
    private String selfId;

    private volatile Instant lastEventAt;

    @Override
    public String name() {
        return "onebot";
    }

    @Override
    public SendResult send(OutboundMessage message) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("user_id", Long.parseLong(message.recipientId()));
            body.put("message", message.text());
            body.put("auto_escape", true);

            Map<String, Object> response = client().post()
                    .uri("/send_private_msg")
                    .body(body)
                    .retrieve()
                    .body(MAP_TYPE);

            if (response == null) {
                return SendResult.failed("EMPTY_RESPONSE", "OneBot 返回空响应");
            }
            Object status = response.get("status");
            Object retcode = response.get("retcode");
            boolean ok = "ok".equals(status) || (retcode instanceof Number n && n.intValue() == 0);
            if (!ok) {
                return SendResult.failed("ONEBOT_ERROR", String.valueOf(response.get("message")));
            }
            return SendResult.ok();
        } catch (RuntimeException ex) {
            log.warn("onebot send failed to={} error={}", message.recipientId(), ex.getMessage());
            return SendResult.failed("SEND_FAILED", ex.getMessage());
        }
    }

    @Override
    public GatewayStatus status() {
        Instant last = lastEventAt;
        // 30 分钟内有事件即视为在线：正常聊天间隔可能超过 15 分钟，窗口太小会误报未连接
        boolean connected = last != null && last.isAfter(Instant.now().minus(Duration.ofMinutes(30)));
        return new GatewayStatus("onebot", connected, selfId, last,
                connected ? "receiving events" : "no recent event");
    }

    public void markEvent() {
        this.lastEventAt = Instant.now();
    }

    private RestClient client() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(20));

        RestClient.Builder builder = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(baseUrl)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE);
        if (token != null && !token.isBlank()) {
            builder.defaultHeader("Authorization", "Bearer " + token);
        }
        return builder.build();
    }
}
