package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模型用量统计（后台概览用）。
 */
@RestController
@RequestMapping("/api/v1/llm")
public class LlmUsageController {

    private final LlmUsageLogRepository repository;

    public LlmUsageController(LlmUsageLogRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/usage")
    public ApiResponse<Map<String, Object>> usage(@RequestParam(defaultValue = "7") int days) {
        int window = Math.min(Math.max(days, 1), 90);
        Instant since = Instant.now().minus(window, ChronoUnit.DAYS);

        List<Map<String, Object>> daily = new ArrayList<>();
        long totalTokens = 0;
        long totalRequests = 0;
        for (Object[] row : repository.dailySince(since)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", String.valueOf(row[0]));
            item.put("requests", ((Number) row[1]).longValue());
            item.put("tokens", ((Number) row[2]).longValue());
            daily.add(item);
            totalRequests += ((Number) row[1]).longValue();
            totalTokens += ((Number) row[2]).longValue();
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", window);
        data.put("totalRequests", totalRequests);
        data.put("totalTokens", totalTokens);
        data.put("daily", daily);
        return ApiResponse.ok(data);
    }
}
