package moe.fanhua.girlfriend.config;

import moe.fanhua.girlfriend.crypto.AesGcmCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * 加密相关 Bean。
 * 生产必须设置 APP_ENCRYPTION_KEY（Base64 的 32 字节）。
 * 未设置时在非生产环境退化为从固定口令派生，仅用于本地开发。
 */
@Configuration
public class CryptoConfig {

    @Bean
    public AesGcmCipher aesGcmCipher(@Value("${app.encryption.key:}") String key,
                                     @Value("${spring.profiles.active:default}") String profile) {
        if (key != null && !key.isBlank()) {
            return new AesGcmCipher(key);
        }
        if ("prod".equals(profile)) {
            throw new IllegalStateException("生产环境必须配置 APP_ENCRYPTION_KEY");
        }
        return new AesGcmCipher(deriveDevKey());
    }

    private byte[] deriveDevKey() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest("girlfriend-dev-only-key".getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 供运维生成密钥：输出 Base64(32 字节)。 */
    public static String generateKey() {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
