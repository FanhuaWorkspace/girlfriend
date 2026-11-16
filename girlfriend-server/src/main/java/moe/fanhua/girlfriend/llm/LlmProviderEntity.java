package moe.fanhua.girlfriend.llm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "llm_providers")
public class LlmProviderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26)
    private String publicId;

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    @Column(name = "provider_type", nullable = false, length = 32)
    private String providerType = "OPENAI_COMPATIBLE";

    @Column(name = "base_url", nullable = false, length = 255)
    private String baseUrl;

    @Column(name = "model", nullable = false, length = 128)
    private String model;

    @Column(name = "api_key_cipher", length = 512)
    private String apiKeyCipher;

    @Column(name = "timeout_ms", nullable = false)
    private int timeoutMs = 30000;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries = 1;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LlmProviderEntity() {
    }

    public LlmProviderEntity(String publicId, String name, String baseUrl, String model, String apiKeyCipher) {
        this.publicId = publicId;
        this.name = name;
        this.baseUrl = baseUrl;
        this.model = model;
        this.apiKeyCipher = apiKeyCipher;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getPublicId() {
        return publicId;
    }

    public String getName() {
        return name;
    }

    public String getProviderType() {
        return providerType;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getModel() {
        return model;
    }

    public String getApiKeyCipher() {
        return apiKeyCipher;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setApiKeyCipher(String apiKeyCipher) {
        this.apiKeyCipher = apiKeyCipher;
        this.updatedAt = Instant.now();
    }

    public void setModel(String model) {
        this.model = model;
        this.updatedAt = Instant.now();
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
        this.updatedAt = Instant.now();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.updatedAt = Instant.now();
    }

    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
        this.updatedAt = Instant.now();
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
        this.updatedAt = Instant.now();
    }
}
