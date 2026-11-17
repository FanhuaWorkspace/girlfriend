package moe.fanhua.girlfriend.system;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统配置读写（管理端）。仅暴露白名单键，避免任意键被写入。
 */
@RestController
@RequestMapping("/api/v1/system/config")
public class SystemConfigController {

    private static final Logger log = LoggerFactory.getLogger(SystemConfigController.class);

    /** 允许通过接口修改的键 */
    private static final Map<String, String> EDITABLE = Map.of(
            SystemConfigService.PROACTIVE_DAILY_LIMIT, "INT",
            SystemConfigService.PROACTIVE_QUIET_START, "STRING",
            SystemConfigService.PROACTIVE_QUIET_END, "STRING",
            SystemConfigService.PROACTIVE_GLOBAL_PAUSED, "BOOLEAN",
            SystemConfigService.EMOTION_ENABLED, "BOOLEAN");

    private final SystemConfigService configService;

    public SystemConfigController(SystemConfigService configService) {
        this.configService = configService;
    }

    public record UpdateRequest(String key, String value) {
    }

    @GetMapping
    public ApiResponse<Map<String, String>> get() {
        Map<String, String> data = new LinkedHashMap<>();
        data.put(SystemConfigService.PROACTIVE_DAILY_LIMIT,
                String.valueOf(configService.dailyLimit()));
        data.put(SystemConfigService.PROACTIVE_QUIET_START,
                configService.quietStart().toString());
        data.put(SystemConfigService.PROACTIVE_QUIET_END,
                configService.quietEnd().toString());
        data.put(SystemConfigService.PROACTIVE_GLOBAL_PAUSED,
                String.valueOf(configService.globalPaused()));
        data.put(SystemConfigService.EMOTION_ENABLED,
                configService.get(SystemConfigService.EMOTION_ENABLED, "true"));
        return ApiResponse.ok(data);
    }

    @PutMapping
    public ApiResponse<Map<String, String>> update(@RequestBody UpdateRequest request) {
        String key = request.key() == null ? "" : request.key().trim();
        String value = request.value() == null ? "" : request.value().trim();
        if (!EDITABLE.containsKey(key)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "不允许修改该配置项：" + key);
        }
        validate(key, value);
        configService.put(key, value);
        log.info("system config updated key={} value={}", key, value);
        return get();
    }

    private void validate(String key, String value) {
        switch (key) {
            case SystemConfigService.PROACTIVE_DAILY_LIMIT -> {
                try {
                    int limit = Integer.parseInt(value);
                    if (limit < 0) {
                        throw new BusinessException(ErrorCode.VALIDATION_FAILED, "上限不能为负");
                    }
                } catch (NumberFormatException ex) {
                    throw new BusinessException(ErrorCode.VALIDATION_FAILED, "上限必须是整数");
                }
            }
            case SystemConfigService.PROACTIVE_QUIET_START, SystemConfigService.PROACTIVE_QUIET_END -> {
                try {
                    java.time.LocalTime.parse(value);
                } catch (RuntimeException ex) {
                    throw new BusinessException(ErrorCode.VALIDATION_FAILED, "时间格式必须为 HH:mm");
                }
            }
            case SystemConfigService.PROACTIVE_GLOBAL_PAUSED, SystemConfigService.EMOTION_ENABLED -> {
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    throw new BusinessException(ErrorCode.VALIDATION_FAILED, "布尔值只能是 true/false");
                }
            }
            default -> {
            }
        }
    }
}
