package moe.fanhua.girlfriend.memory.remote;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 远程记忆服务配置（P5）。默认关闭，灰度开启。
 */
@ConfigurationProperties(prefix = "app.memory.remote")
public class MemoryRemoteProperties {

    /** 是否启用远程记忆服务（关闭时回退到本地规则检索） */
    private boolean enabled = false;
    /** memory-service 地址，仅内网 */
    private String baseUrl = "http://memory-service:8100";
    /** 服务令牌，来自环境变量 */
    private String token = "";
    /** 检索超时（毫秒），超过即回退本地检索 */
    private long timeoutMs = 800;
    /** 是否在回复后异步抽取 */
    private boolean extractEnabled = true;
    /** 管理端读取超时（列表/统计），比对话链路宽松 */
    private long adminTimeoutMs = 3000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public long getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(long timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public boolean isExtractEnabled() {
        return extractEnabled;
    }

    public void setExtractEnabled(boolean extractEnabled) {
        this.extractEnabled = extractEnabled;
    }

    public long getAdminTimeoutMs() {
        return adminTimeoutMs;
    }

    public void setAdminTimeoutMs(long adminTimeoutMs) {
        this.adminTimeoutMs = adminTimeoutMs;
    }
}
