package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.crypto.AesGcmCipher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容协议客户端：超时、重试、用量记录。
 */
@Component
public class OpenAiCompatibleClient implements LlmGateway {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleClient.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private final LlmProviderRepository providerRepository;
    private final LlmUsageLogRepository usageRepository;
    private final AesGcmCipher cipher;

    public OpenAiCompatibleClient(LlmProviderRepository providerRepository,
                                  LlmUsageLogRepository usageRepository,
                                  AesGcmCipher cipher) {
        this.providerRepository = providerRepository;
        this.usageRepository = usageRepository;
        this.cipher = cipher;
    }

    @Override
    public LlmResponse complete(LlmRequest request, Long conversationId) {
        LlmProviderEntity provider = providerRepository.findByEnabledTrueOrderByIdAsc().stream()
                .findFirst()
                .orElseThrow(() -> new LlmException("NO_PROVIDER", "没有可用的 LLM Provider"));

        String apiKey = provider.getApiKeyCipher() == null ? "" : cipher.decrypt(provider.getApiKeyCipher());
        String model = request.model() != null ? request.model() : provider.getModel();

        int attempts = Math.max(1, provider.getMaxRetries() + 1);
        long started = System.nanoTime();
        String lastError = "UNKNOWN";

        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                Map<String, Object> body = buildBody(request, model);
                Map<String, Object> response = call(provider, apiKey, body);
                LlmResponse parsed = parse(response, model, started);
                usageRepository.save(LlmUsageLogEntity.success(provider.getId(), conversationId,
                        parsed.promptTokens(), parsed.completionTokens(), (int) parsed.latencyMs()));
                return parsed;
            } catch (RuntimeException ex) {
                lastError = classify(ex);
                log.warn("llm call failed attempt={}/{} code={} message={}", attempt, attempts, lastError, ex.getMessage());
                if (attempt < attempts) {
                    sleepQuietly(1000L * attempt);
                }
            }
        }

        int latency = (int) ((System.nanoTime() - started) / 1_000_000);
        usageRepository.save(LlmUsageLogEntity.failure(provider.getId(), conversationId, latency, lastError));
        throw new LlmException(lastError, "模型调用失败：" + lastError);
    }

    private Map<String, Object> buildBody(LlmRequest request, String model) {
        List<Map<String, String>> messages = new ArrayList<>();
        for (LlmMessage m : request.messages()) {
            messages.add(Map.of("role", m.role(), "content", m.content()));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("stream", false);
        if (request.maxTokens() != null) {
            body.put("max_tokens", request.maxTokens());
        }
        if (request.temperature() != null) {
            body.put("temperature", request.temperature());
        }
        return body;
    }

    /** 复用 RestClient（含连接池），避免每次调用重建连接 */
    private final java.util.Map<String, RestClient> clients = new java.util.concurrent.ConcurrentHashMap<>();

    private Map<String, Object> call(LlmProviderEntity provider, String apiKey, Map<String, Object> body) {
        String key = provider.getPublicId() + "|" + provider.getBaseUrl() + "|" + provider.getTimeoutMs()
                + "|" + Integer.toHexString(apiKey.hashCode());
        RestClient client = clients.computeIfAbsent(key, k -> {
            JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
            factory.setReadTimeout(Duration.ofMillis(provider.getTimeoutMs()));
            return RestClient.builder()
                    .requestFactory(factory)
                    .baseUrl(provider.getBaseUrl())
                    .defaultHeader("Authorization", "Bearer " + apiKey)
                    .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                    .build();
        });

        Map<String, Object> response = client.post()
                .uri("/v1/chat/completions")
                .body(body)
                .retrieve()
                .body(MAP_TYPE);
        if (response == null) {
            throw new LlmException("EMPTY_RESPONSE", "上游返回空响应");
        }
        return response;
    }

    @SuppressWarnings("unchecked")
    private LlmResponse parse(Map<String, Object> response, String model, long startedNanos) {
        List<Map<String, Object>> choices = (List<Map<String, Object>>) response.get("choices");
        if (choices == null || choices.isEmpty()) {
            throw new LlmException("EMPTY_CHOICES", "上游未返回 choices");
        }
        Map<String, Object> message = (Map<String, Object>) choices.getFirst().get("message");
        String content = message == null ? null : (String) message.get("content");
        if (content == null || content.isBlank()) {
            throw new LlmException("EMPTY_CONTENT", "模型返回空内容");
        }
        int promptTokens = 0;
        int completionTokens = 0;
        int reasoningTokens = 0;
        Object usageObj = response.get("usage");
        if (usageObj instanceof Map<?, ?> usage) {
            promptTokens = asInt(usage.get("prompt_tokens"));
            completionTokens = asInt(usage.get("completion_tokens"));
            Object details = usage.get("completion_tokens_details");
            if (details instanceof Map<?, ?> d) {
                reasoningTokens = asInt(d.get("reasoning_tokens"));
            }
        }
        long latency = (System.nanoTime() - startedNanos) / 1_000_000;
        String actualModel = response.get("model") instanceof String s ? s : model;
        return new LlmResponse(content.trim(), actualModel, promptTokens, completionTokens, reasoningTokens, latency);
    }

    private int asInt(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }

    private String classify(RuntimeException ex) {
        if (ex instanceof LlmException le) {
            return le.errorCode();
        }
        String message = String.valueOf(ex.getMessage());
        if (message.contains("timed out") || message.contains("Timeout")) {
            return "TIMEOUT";
        }
        if (message.contains("401")) {
            return "UNAUTHORIZED";
        }
        if (message.contains("429")) {
            return "RATE_LIMITED";
        }
        if (message.contains("5")) {
            return "UPSTREAM_5XX";
        }
        return "UPSTREAM_ERROR";
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
