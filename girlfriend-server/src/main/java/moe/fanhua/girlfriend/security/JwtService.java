package moe.fanhua.girlfriend.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * 极简 HS256 JWT（不引入额外依赖）。
 * 密钥来自 APP_JWT_SECRET；未配置时使用开发默认值（生产必须覆盖）。
 */
@Service
public class JwtService {

    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64URL_DECODER = Base64.getUrlDecoder();

    private final byte[] secret;
    private final long ttlSeconds;

    public JwtService(@Value("${app.jwt.secret:dev-only-jwt-secret-change-me}") String secret,
                      @Value("${app.jwt.ttl-seconds:7200}") long ttlSeconds) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
    }

    public String issue(String username) {
        long now = Instant.now().getEpochSecond();
        String header = B64URL.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = B64URL.encodeToString(("{\"sub\":\"" + username + "\",\"iat\":" + now
                + ",\"exp\":" + (now + ttlSeconds) + "}").getBytes(StandardCharsets.UTF_8));
        String signingInput = header + "." + payload;
        return signingInput + "." + B64URL.encodeToString(hmac(signingInput));
    }

    public Optional<String> verify(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        String signingInput = parts[0] + "." + parts[1];
        String expected = B64URL.encodeToString(hmac(signingInput));
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        String payload = new String(B64URL_DECODER.decode(parts[1]), StandardCharsets.UTF_8);
        long exp = extractLong(payload, "exp");
        if (exp > 0 && exp < Instant.now().getEpochSecond()) {
            return Optional.empty();
        }
        String sub = extractString(payload, "sub");
        return sub == null || sub.isBlank() ? Optional.empty() : Optional.of(sub);
    }

    public long ttlSeconds() {
        return ttlSeconds;
    }

    private byte[] hmac(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("JWT 签名失败", ex);
        }
    }

    private long extractLong(String payload, String key) {
        String needle = "\"" + key + "\":";
        int idx = payload.indexOf(needle);
        if (idx < 0) {
            return 0;
        }
        int start = idx + needle.length();
        int end = start;
        while (end < payload.length() && (Character.isDigit(payload.charAt(end)) || payload.charAt(end) == '-')) {
            end++;
        }
        try {
            return Long.parseLong(payload.substring(start, end));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private String extractString(String payload, String key) {
        String needle = "\"" + key + "\":\"";
        int idx = payload.indexOf(needle);
        if (idx < 0) {
            return null;
        }
        int start = idx + needle.length();
        int end = payload.indexOf('"', start);
        return end < 0 ? null : payload.substring(start, end);
    }
}
