package moe.fanhua.girlfriend.llm;

/**
 * Provider 对外视图：Key 永远只返回掩码。
 */
public record LlmProviderView(
        String publicId,
        String name,
        String baseUrl,
        String model,
        String apiKeyMasked,
        int timeoutMs,
        int maxRetries,
        boolean enabled) {

    public static LlmProviderView of(LlmProviderEntity e) {
        return new LlmProviderView(
                e.getPublicId(),
                e.getName(),
                e.getBaseUrl(),
                e.getModel(),
                mask(e.getApiKeyCipher()),
                e.getTimeoutMs(),
                e.getMaxRetries(),
                e.isEnabled());
    }

    /** 密文不参与展示，统一显示为固定掩码；真实 Key 永不返回。 */
    private static String mask(String cipher) {
        return cipher == null || cipher.isBlank() ? "" : "sk-****";
    }
}
