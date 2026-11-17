package moe.fanhua.girlfriend.system;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统级接口：健康检查。
 */
@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    private final JdbcTemplate jdbcTemplate;
    private final moe.fanhua.girlfriend.llm.LlmProviderService providerService;
    private final moe.fanhua.girlfriend.gateway.MessagingGateway gateway;
    private final String version;
    private final Instant startedAt = Instant.now();

    public SystemController(JdbcTemplate jdbcTemplate,
                            moe.fanhua.girlfriend.llm.LlmProviderService providerService,
                            moe.fanhua.girlfriend.gateway.MessagingGateway gateway,
                            @Value("${app.version:0.1.0}") String version) {
        this.jdbcTemplate = jdbcTemplate;
        this.providerService = providerService;
        this.gateway = gateway;
        this.version = version;
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> components = new LinkedHashMap<>();
        boolean dbUp = checkDatabase();
        boolean llmConfigured = providerService.hasEnabledProvider();
        components.put("database", dbUp ? "UP" : "DOWN");
        components.put("llm", llmConfigured ? "CONFIGURED" : "NOT_CONFIGURED");
        components.put("gateway", gateway.status().connected() ? "CONNECTED" : "DISCONNECTED");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", dbUp ? "UP" : "DOWN");
        data.put("components", components);
        data.put("version", version);
        data.put("uptimeSeconds", Instant.now().getEpochSecond() - startedAt.getEpochSecond());
        data.put("timestamp", Instant.now().toString());
        return ApiResponse.ok(data);
    }

    private boolean checkDatabase() {
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return one != null && one == 1;
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
