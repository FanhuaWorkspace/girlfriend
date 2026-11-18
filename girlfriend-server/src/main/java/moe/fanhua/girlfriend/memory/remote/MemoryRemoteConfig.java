package moe.fanhua.girlfriend.memory.remote;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 仅在 app.memory.remote.enabled=true 时创建远程客户端；否则对话走本地规则检索。
 */
@Configuration
@EnableConfigurationProperties(MemoryRemoteProperties.class)
public class MemoryRemoteConfig {

    @Bean
    @ConditionalOnProperty(prefix = "app.memory.remote", name = "enabled", havingValue = "true")
    public MemoryRemoteClient memoryRemoteClient(MemoryRemoteProperties properties) {
        return new HttpMemoryRemoteClient(properties);
    }
}
