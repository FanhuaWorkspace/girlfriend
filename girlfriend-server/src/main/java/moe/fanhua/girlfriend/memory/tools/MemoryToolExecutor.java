package moe.fanhua.girlfriend.memory.tools;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * 执行记忆工具。安全规则：
 * 1. scope / owner / 会话一律取自 ToolContext，模型只能提供 query / publicId；
 * 2. 删除类工具必须 allowDelete=true（默认 false，模型无法开启）；
 * 3. 任何失败返回错误文本，不抛给对话链路。
 */
public class MemoryToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(MemoryToolExecutor.class);

    private final MemoryRemoteClient client;

    public MemoryToolExecutor(MemoryRemoteClient client) {
        this.client = client;
    }

    public String execute(ToolCall call, ToolContext ctx) {
        try {
            Map<?, ?> args = parse(call.arguments());
            String query = stringArg(args, "query");
            String publicId = stringArg(args, "publicId");
            return switch (call.name()) {
                case "search_memory" -> {
                    if (query == null || query.isBlank()) {
                        yield "参数错误：query 不能为空";
                    }
                    yield JsonCodec.write(Map.of("memories",
                            client.search(ctx.scopeId(), query, 5)));
                }
                case "get_memory" -> {
                    if (publicId == null || publicId.isBlank()) {
                        yield "参数错误：publicId 不能为空";
                    }
                    yield client.getMemoryJson(ctx.scopeId(), publicId);
                }
                case "get_memory_timeline" -> {
                    if (publicId == null || publicId.isBlank()) {
                        yield "参数错误：publicId 不能为空";
                    }
                    yield client.getTimelineJson(ctx.scopeId(), publicId);
                }
                case "delete_memory" -> {
                    if (!ctx.allowDelete()) {
                        yield "拒绝执行：删除记忆需要用户显式授权";
                    }
                    if (publicId == null || publicId.isBlank()) {
                        yield "参数错误：publicId 不能为空";
                    }
                    client.delete(ctx.scopeId(), publicId);
                    yield "{\"deleted\":true}";
                }
                default -> "未知工具：" + call.name();
            };
        } catch (RuntimeException ex) {
            log.warn("tool {} failed: {}", call.name(), ex.getMessage());
            return "工具执行失败：" + ex.getMessage();
        }
    }

    private Map<?, ?> parse(String arguments) {
        if (arguments == null || arguments.isBlank()) {
            return Map.of();
        }
        try {
            return JsonCodec.read(arguments, Map.class);
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    private String stringArg(Map<?, ?> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
