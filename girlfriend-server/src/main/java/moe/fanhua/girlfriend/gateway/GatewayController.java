package moe.fanhua.girlfriend.gateway;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.conversation.InboundMessage;
import moe.fanhua.girlfriend.conversation.ReplyResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * OneBot 11 HTTP 上报入口。
 *
 * 鉴权支持三种（任一通过即可）：
 * 1. OneBot 规范签名 X-Signature: sha1=HMAC-SHA1(body, secret)
 * 2. 自定义头 X-Gateway-Secret
 * 3. Authorization: Bearer &lt;onebot token&gt;
 */
@RestController
@RequestMapping("/api/v1/gateway")
public class GatewayController {

    private static final Logger log = LoggerFactory.getLogger(GatewayController.class);

    private final OneBotEventParser parser;
    private final GatewayOrchestrator orchestrator;
    private final MessagingGateway gateway;

    @Value("${app.gateway.secret:}")
    private String secret;

    @Value("${app.gateway.onebot.token:}")
    private String onebotToken;

    public GatewayController(OneBotEventParser parser, GatewayOrchestrator orchestrator,
                             MessagingGateway gateway) {
        this.parser = parser;
        this.orchestrator = orchestrator;
        this.gateway = gateway;
    }

    @PostMapping("/onebot/event")
    public ApiResponse<Map<String, Object>> onEvent(
            @RequestHeader(value = "X-Gateway-Secret", required = false) String providedSecret,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody String rawBody) {

        if (!isAuthorized(providedSecret, authorization, signature, rawBody)) {
            log.warn("gateway auth rejected: xSecret={} auth={} sig={} bodyLen={}",
                    providedSecret != null, authorization != null, signature != null, rawBody.length());
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "网关密钥不匹配");
        }
        if (gateway instanceof OneBotGateway oneBot) {
            oneBot.markEvent();
        }

        Map<String, Object> body = JsonCodec.read(rawBody, Map.class);

        Map<String, Object> result = new LinkedHashMap<>();
        Optional<InboundMessage> parsed = parser.parse(body);
        if (parsed.isEmpty()) {
            result.put("handled", false);
            result.put("reason", "ignored_non_private_text");
            return ApiResponse.ok(result);
        }
        ReplyResult reply = orchestrator.handle(parsed.get());
        result.put("handled", true);
        result.put("duplicate", reply.duplicate());
        result.put("degraded", reply.degraded());
        return ApiResponse.ok(result);
    }

    @GetMapping("/status")
    public ApiResponse<GatewayStatus> status() {
        return ApiResponse.ok(gateway.status());
    }

    boolean isAuthorized(String xSecret, String authorization, String signature, String rawBody) {
        boolean secretConfigured = secret != null && !secret.isBlank();
        boolean tokenConfigured = onebotToken != null && !onebotToken.isBlank();
        if (!secretConfigured && !tokenConfigured) {
            return true;
        }
        if (secretConfigured && secret.equals(xSecret)) {
            return true;
        }
        if (tokenConfigured && authorization != null && authorization.equals("Bearer " + onebotToken)) {
            return true;
        }
        if (secretConfigured && signature != null && rawBody != null) {
            String actual = signature.startsWith("sha1=") ? signature.substring(5) : signature;
            // 不同 OneBot 实现可能用 secret 或 token 作为 HMAC 密钥，两种都接受；大小写不敏感
            for (String key : new String[]{secret, onebotToken}) {
                if (key != null && !key.isBlank()
                        && actual.equalsIgnoreCase(hmacSha1Hex(rawBody, key))) {
                    return true;
                }
            }
            log.warn("gateway signature mismatch len={} sig={}", rawBody.length(), signature);
        }
        return false;
    }

    private String hmacSha1Hex(String body, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            log.warn("hmac failed: {}", ex.getMessage());
            return "";
        }
    }
}
