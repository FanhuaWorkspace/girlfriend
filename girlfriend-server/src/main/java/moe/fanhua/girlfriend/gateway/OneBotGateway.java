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

    /**
     * NapCat 扩展接口：把会话标记为"正在输入"（event_type=1）。
     * 协议端不支持时静默失败，不影响正常发送。
     */
    @Override
    public boolean typing(String recipientId) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("user_id", Long.parseLong(recipientId));
            body.put("event_type", 1);

            // 独立短超时客户端：协议端不支持该接口时不能拖慢发送
            JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                    HttpClient.newBuilder().connectTimeout(Duration.ofMillis(200)).build());
            factory.setReadTimeout(Duration.ofMillis(300));
            RestClient.Builder builder = RestClient.builder().requestFactory(factory).baseUrl(baseUrl);
            if (token != null && !token.isBlank()) {
                builder.defaultHeader("Authorization", "Bearer " + token);
            }

            Map<String, Object> response = builder.build().post()
                    .uri("/set_input_status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(MAP_TYPE);
            Object retcode = response == null ? null : response.get("retcode");
            return retcode instanceof Number n && n.intValue() == 0;
        } catch (RuntimeException ex) {
            log.debug("onebot typing failed to={} error={}", recipientId, ex.getMessage());
            return false;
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

    private volatile RestClient cachedClient;

    private RestClient client() {
        RestClient existing = cachedClient;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (cachedClient == null) {
                cachedClient = buildClient();
            }
            return cachedClient;
        }
    }

    private RestClient buildClient() {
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

