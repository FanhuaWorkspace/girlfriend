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

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnProperty(prefix = "app.memory.remote", name = "enabled", havingValue = "true")
    public java.util.concurrent.ExecutorService memoryExtractionExecutor() {
        // 专用线程池：避免抽取任务占用公共 ForkJoinPool
        return java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "memory-extract");
            t.setDaemon(true);
            return t;
        });
    }

    @Bean
    @ConditionalOnProperty(prefix = "app.memory.remote", name = "enabled", havingValue = "true")
    public moe.fanhua.girlfriend.memory.tools.MemoryToolExecutor memoryToolExecutor(MemoryRemoteClient client) {
        return new moe.fanhua.girlfriend.memory.tools.MemoryToolExecutor(client);
    }

    @Bean
    @ConditionalOnProperty(prefix = "app.tools", name = "enabled", havingValue = "true")
    public moe.fanhua.girlfriend.memory.tools.MemoryTools memoryTools(
            moe.fanhua.girlfriend.llm.LlmProviderRepository providerRepository,
            moe.fanhua.girlfriend.crypto.AesGcmCipher cipher,
            moe.fanhua.girlfriend.memory.tools.MemoryToolExecutor executor,
            @org.springframework.beans.factory.annotation.Value("${app.tools.intent-keywords:}") String keywords) {
        return new moe.fanhua.girlfriend.memory.tools.MemoryTools(providerRepository, cipher, executor, keywords);
    }
}


