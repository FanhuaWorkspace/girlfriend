package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.crypto.AesGcmCipher;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Provider 管理：增删改查、Key 加密与掩码、启动时从环境变量播种。
 */
@Service
public class LlmProviderService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LlmProviderService.class);

    private final LlmProviderRepository repository;
    private final AesGcmCipher cipher;

    @Value("${app.llm.seed.enabled:true}")
    private boolean seedEnabled;

    @Value("${app.llm.seed.base-url:}")
    private String seedBaseUrl;

    @Value("${app.llm.seed.model:}")
    private String seedModel;

    @Value("${app.llm.seed.api-key:}")
    private String seedApiKey;

    public LlmProviderService(LlmProviderRepository repository, AesGcmCipher cipher) {
        this.repository = repository;
        this.cipher = cipher;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!seedEnabled || seedApiKey == null || seedApiKey.isBlank()) {
            return;
        }
        if (!repository.findByEnabledTrueOrderByIdAsc().isEmpty()) {
            return;
        }
        String baseUrl = seedBaseUrl == null || seedBaseUrl.isBlank() ? "https://api.deepseek.com" : seedBaseUrl;
        String model = seedModel == null || seedModel.isBlank() ? "deepseek-flash" : seedModel;
        LlmProviderEntity entity = new LlmProviderEntity(
                newPublicId(), "default", baseUrl, model, cipher.encrypt(seedApiKey.trim()));
        repository.save(entity);
        log.info("seeded default llm provider baseUrl={} model={}", baseUrl, model);
    }

    @Transactional(readOnly = true)
    public List<LlmProviderView> list() {
        return repository.findAll().stream().map(LlmProviderView::of).toList();
    }

    @Transactional(readOnly = true)
    public LlmProviderView get(String publicId) {
        return LlmProviderView.of(find(publicId));
    }

    @Transactional
    public LlmProviderView create(String name, String baseUrl, String model, String apiKey) {
        if (name == null || name.isBlank() || model == null || model.isBlank() || baseUrl == null || baseUrl.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "name/baseUrl/model 不能为空");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "apiKey 不能为空");
        }
        LlmProviderEntity entity = new LlmProviderEntity(newPublicId(), name, baseUrl, model, cipher.encrypt(apiKey));
        return LlmProviderView.of(repository.save(entity));
    }

    @Transactional
    public LlmProviderView update(String publicId, String baseUrl, String model, String apiKey, Boolean enabled) {
        LlmProviderEntity entity = find(publicId);
        if (baseUrl != null && !baseUrl.isBlank()) {
            entity.setBaseUrl(baseUrl);
        }
        if (model != null && !model.isBlank()) {
            entity.setModel(model);
        }
        if (apiKey != null && !apiKey.isBlank()) {
            entity.setApiKeyCipher(cipher.encrypt(apiKey));
        }
        if (enabled != null) {
            entity.setEnabled(enabled);
        }
        return LlmProviderView.of(repository.save(entity));
    }

    @Transactional
    public void delete(String publicId) {
        repository.delete(find(publicId));
    }

    @Transactional(readOnly = true)
    public LlmProviderEntity activeEntity() {
        return repository.findByEnabledTrueOrderByIdAsc().stream()
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "没有可用的 LLM Provider"));
    }

    @Transactional(readOnly = true)
    public boolean hasEnabledProvider() {
        return !repository.findByEnabledTrueOrderByIdAsc().isEmpty();
    }

    private LlmProviderEntity find(String publicId) {
        return repository.findByPublicId(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Provider 不存在"));
    }

    private String newPublicId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 26);
    }
}
