package moe.fanhua.girlfriend.memory.remote;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 基于 HTTP 的远程记忆客户端。超时短、失败即抛，由调用方回退本地检索。
 */
public class HttpMemoryRemoteClient implements MemoryRemoteClient {

    private static final Logger log = LoggerFactory.getLogger(HttpMemoryRemoteClient.class);

    private final HttpClient http;
    private final MemoryRemoteProperties props;

    public HttpMemoryRemoteClient(MemoryRemoteProperties props) {
        this.props = props;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(Math.max(300, props.getTimeoutMs())))
                .build();
    }

    @Override
    public List<String> search(String scopeId, String query, int limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        body.put("limit", limit);

        String json = post("/v1/memories/search", body, props.getTimeoutMs(), scopeId, null);
        SearchResponse response = JsonCodec.read(json, SearchResponse.class);
        if (response == null || response.data() == null || response.data().items() == null) {
            return List.of();
        }
        return response.data().items().stream()
                .map(Item::content)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public void extract(String scopeId, long ownerId, String conversationId, Long messageId, String text) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        body.put("conversation_id", conversationId);
        if (messageId != null) {
            body.put("message_id", messageId);
        }
        post("/v1/memories/extract", body, Math.max(5_000L, props.getTimeoutMs() * 5), scopeId, ownerId);
    }

    private String post(String path, Map<String, Object> body, long timeoutMs, String scopeId, Long ownerId) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(props.getBaseUrl() + path))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + props.getToken())
                .header("X-Scope-Id", scopeId == null ? "" : scopeId)
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.write(body)));
        if (ownerId != null) {
            builder.header("X-Owner-Id", String.valueOf(ownerId));
        }

        try {
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                String detail = response.body() == null ? "" : response.body();
                if (detail.length() > 300) {
                    detail = detail.substring(0, 300);
                }
                if (response.statusCode() == 409) {
                    // 乐观锁冲突：透传给调用方，由全局异常处理映射为 CONFLICT
                    throw new moe.fanhua.girlfriend.common.exception.BusinessException(
                            moe.fanhua.girlfriend.common.api.ErrorCode.CONFLICT, "记忆版本冲突：" + detail);
                }
                throw new IllegalStateException("memory-service " + path + " returned "
                        + response.statusCode() + " body=" + detail);
            }
            return response.body();
        } catch (moe.fanhua.girlfriend.common.exception.BusinessException ex) {
            throw ex;   // 冲突等业务异常必须透传
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("memory-service interrupted", ex);
        } catch (Exception ex) {
            log.debug("remote memory call failed path={} error={}", path, ex.getMessage());
            throw new IllegalStateException("memory-service unavailable: " + ex.getMessage(), ex);
        }
    }

    @Override
    public String getMemoryJson(String scopeId, String publicId) {
        return get("/v1/memories/" + publicId, scopeId);
    }

    @Override
    public String getTimelineJson(String scopeId, String publicId) {
        return get("/v1/memories/" + publicId + "/timeline", scopeId);
    }

    @Override
    public void delete(String scopeId, String publicId) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(props.getBaseUrl() + "/v1/memories/" + publicId))
                .timeout(Duration.ofMillis(props.getTimeoutMs()))
                .header("Authorization", "Bearer " + props.getToken())
                .header("X-Scope-Id", scopeId == null ? "" : scopeId)
                .header("X-Authorization-Ref", "conversation-tool")
                .DELETE()
                .build();
        send(request, "/v1/memories/{id}");
    }

    @Override
    public String listMemories(String scopeId, String status, int limit) {
        String query = status == null || status.isBlank() ? "" : "?status=" + status;
        String sep = query.isEmpty() ? "?" : "&";
        return get("/v1/memories" + query + sep + "limit=" + limit, scopeId, props.getAdminTimeoutMs());
    }

    @Override
    public String stats() {
        return get("/v1/stats", null, props.getAdminTimeoutMs());
    }

    @Override
    public String deadEvents(int limit) {
        return get("/v1/outbox/dead?limit=" + limit, null, props.getAdminTimeoutMs());
    }

    @Override
    public void retryDead() {
        post("/v1/outbox/retry-dead", Map.of(), props.getTimeoutMs() * 5, null, null);
    }

    @Override
    public void approve(String scopeId, String publicId, String reason) {
        post("/v1/memories/" + publicId + "/approve", Map.of("reason", reason == null ? "" : reason),
                props.getTimeoutMs() * 5, scopeId, null);
    }

    @Override
    public void reject(String scopeId, String publicId, String reason) {
        post("/v1/memories/" + publicId + "/reject", Map.of("reason", reason == null ? "" : reason),
                props.getTimeoutMs() * 5, scopeId, null);
    }

    @Override
    public String purgeAll(String scopeId, String confirm) {
        return post("/v1/memories/purge", Map.of("confirm", confirm), props.getTimeoutMs() * 10, scopeId, null);
    }

    @Override
    public String updateMemory(String scopeId, String publicId, String content, int expectedVersion, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", content);
        body.put("expected_version", expectedVersion);
        body.put("change_reason", reason == null ? "" : reason);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(props.getBaseUrl() + "/v1/memories/" + publicId))
                .timeout(Duration.ofMillis(props.getTimeoutMs() * 5))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + props.getToken())
                .header("X-Scope-Id", scopeId == null ? "" : scopeId)
                .header("X-Reviewer", "admin")
                .PUT(HttpRequest.BodyPublishers.ofString(JsonCodec.write(body)))
                .build();
        return send(request, "/v1/memories/{id}");
    }

    private String get(String path, String scopeId) {
        return get(path, scopeId, props.getTimeoutMs());
    }

    private String get(String path, String scopeId, long timeoutMs) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(props.getBaseUrl() + path))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Authorization", "Bearer " + props.getToken())
                .header("X-Scope-Id", scopeId == null ? "" : scopeId)
                .GET()
                .build();
        return send(request, path);
    }

    private String send(HttpRequest request, String label) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                if (response.statusCode() == 409) {
                    String detail = response.body() == null ? "" : response.body();
                    if (detail.length() > 200) {
                        detail = detail.substring(0, 200);
                    }
                    throw new moe.fanhua.girlfriend.common.exception.BusinessException(
                            moe.fanhua.girlfriend.common.api.ErrorCode.CONFLICT, "记忆版本冲突：" + detail);
                }
                throw new IllegalStateException("memory-service " + label + " returned " + response.statusCode());
            }
            return response.body();
        } catch (moe.fanhua.girlfriend.common.exception.BusinessException ex) {
            throw ex;   // 冲突等业务异常必须透传
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("memory-service interrupted", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("memory-service unavailable: " + ex.getMessage(), ex);
        }
    }

    public record SearchResponse(Data data) {
    }

    public record Data(List<Item> items) {
    }

    public record Item(String publicId, String content, String category) {
    }
}







