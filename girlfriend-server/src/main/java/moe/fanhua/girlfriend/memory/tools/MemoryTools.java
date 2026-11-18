package moe.fanhua.girlfriend.memory.tools;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.crypto.AesGcmCipher;
import moe.fanhua.girlfriend.llm.LlmProviderEntity;
import moe.fanhua.girlfriend.llm.LlmProviderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 记忆工具编排（P6）：
 * 1) 先用关键词做**意图门槛**（避免每条消息都多一次模型调用）；
 * 2) 命中后请模型决定是否调工具（DeepSeek 支持 function calling，已实测）；
 * 3) 工具由服务端执行，身份取自 ToolContext。
 */
public class MemoryTools {

    private static final Logger log = LoggerFactory.getLogger(MemoryTools.class);

    /** 只有这些工具会暴露给模型；propose/delete 需要用户显式授权，不暴露。 */
    private static final List<Map<String, Object>> EXPOSED_TOOLS = List.of(
            tool("search_memory", "搜索长期记忆（用户偏好、事实、约定等）", Map.of(
                    "query", Map.of("type", "string", "description", "检索关键词"))),
            tool("get_memory", "按 id 读取单条记忆详情", Map.of(
                    "publicId", Map.of("type", "string", "description", "记忆 publicId"))),
            tool("get_memory_timeline", "读取某条记忆的版本与审核历史", Map.of(
                    "publicId", Map.of("type", "string", "description", "记忆 publicId")))
    );

    private static final List<String> DEFAULT_KEYWORDS = List.of(
            "记忆", "记得", "之前", "以前", "我说过", "还记得", "上次");

    private final LlmProviderRepository providerRepository;
    private final AesGcmCipher cipher;
    private final MemoryToolExecutor executor;
    private final List<String> keywords;

    public MemoryTools(LlmProviderRepository providerRepository, AesGcmCipher cipher,
                       MemoryToolExecutor executor,
                       @org.springframework.beans.factory.annotation.Value("${app.tools.intent-keywords:}") String extraKeywords) {
        this.providerRepository = providerRepository;
        this.cipher = cipher;
        this.executor = executor;
        List<String> list = new ArrayList<>(DEFAULT_KEYWORDS);
        if (extraKeywords != null && !extraKeywords.isBlank()) {
            for (String k : extraKeywords.split(",")) {
                if (!k.isBlank()) {
                    list.add(k.trim());
                }
            }
        }
        this.keywords = List.copyOf(list);
    }

    /** 意图门槛：命中关键词才值得多花一次模型调用。 */
    public boolean looksMemoryRelated(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return keywords.stream().anyMatch(text::contains);
    }

    /** 返回可直接拼进上下文的工具结果文本；任何失败都返回空列表（不影响对话）。 */
    public List<String> collect(String userText, ToolContext ctx) {
        if (!looksMemoryRelated(userText)) {
            return List.of();
        }
        List<ToolCall> calls = plan(userText);
        if (!calls.isEmpty()) {
            log.info("memory tools planned: {}", calls.stream().map(ToolCall::name).toList());
        }
        List<String> results = new ArrayList<>();
        for (ToolCall call : calls) {
            String output = executor.execute(call, ctx);
            results.add("【" + call.name() + "】" + output);
        }
        return results;
    }

    private List<ToolCall> plan(String userText) {
        try {
            LlmProviderEntity provider = providerRepository.findByEnabledTrueOrderByIdAsc().stream()
                    .findFirst()
                    .orElse(null);
            if (provider == null) {
                return List.of();
            }
            String apiKey = provider.getApiKeyCipher() == null ? "" : cipher.decrypt(provider.getApiKeyCipher());

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", provider.getModel());
            body.put("messages", List.of(Map.of("role", "user", "content", userText)));
            body.put("tools", EXPOSED_TOOLS);
            body.put("tool_choice", "auto");
            body.put("max_tokens", 200);
            body.put("temperature", 0.2);

            String json = post(provider, apiKey, body);
            return parseToolCalls(json);
        } catch (RuntimeException ex) {
            log.warn("tool planning failed: {}", ex.getMessage());
            return List.of();
        }
    }

    private String post(LlmProviderEntity provider, String apiKey, Map<String, Object> body) {
        Duration timeout = Duration.ofMillis(provider.getTimeoutMs());
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(timeout);

        RestClient client = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(provider.getBaseUrl())
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();

        Map<?, ?> response = client.post()
                .uri("/v1/chat/completions")
                .body(body)
                .retrieve()
                .body(Map.class);
        return response == null ? "{}" : JsonCodec.write(response);
    }

    /** 解析 choices[0].message.tool_calls（独立静态方法便于单测）。 */
    @SuppressWarnings("unchecked")
    static List<ToolCall> parseToolCalls(String json) {
        List<ToolCall> calls = new ArrayList<>();
        try {
            Map<String, Object> root = JsonCodec.read(json, Map.class);
            Object choicesObj = root.get("choices");
            if (!(choicesObj instanceof List<?> choices) || choices.isEmpty()) {
                return calls;
            }
            Map<String, Object> choice = (Map<String, Object>) choices.get(0);
            Map<String, Object> message = (Map<String, Object>) choice.get("message");
            if (message == null) {
                return calls;
            }
            Object toolCalls = message.get("tool_calls");
            if (!(toolCalls instanceof List<?> list)) {
                return calls;
            }
            for (Object item : list) {
                Map<String, Object> call = (Map<String, Object>) item;
                Map<String, Object> function = (Map<String, Object>) call.get("function");
                if (function == null) {
                    continue;
                }
                calls.add(new ToolCall(String.valueOf(function.get("name")),
                        String.valueOf(function.get("arguments"))));
            }
        } catch (RuntimeException ex) {
            log.debug("parse tool calls failed: {}", ex.getMessage());
        }
        return calls;
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> properties) {
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", name);
        function.put("description", description);
        function.put("parameters", Map.of(
                "type", "object",
                "properties", properties,
                "required", List.copyOf(properties.keySet())));
        return Map.of("type", "function", "function", function);
    }

}



