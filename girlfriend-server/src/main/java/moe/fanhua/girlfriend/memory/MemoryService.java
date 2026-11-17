package moe.fanhua.girlfriend.memory;

import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.conversation.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 记忆生命周期：抽取 → 审核 → 检索 → 维护。
 */
@Service
public class MemoryService {

    private static final Logger log = LoggerFactory.getLogger(MemoryService.class);

    private final MemoryRepository repository;
    private final MemoryExtractor extractor;
    private final UserRepository userRepository;

    public MemoryService(MemoryRepository repository, MemoryExtractor extractor, UserRepository userRepository) {
        this.repository = repository;
        this.extractor = extractor;
        this.userRepository = userRepository;
    }

    /** v1 单用户：取第一个用户作为记忆归属。 */
    @Transactional(readOnly = true)
    public Long currentUserId() {
        return userRepository.findAll(PageRequest.of(0, 1)).stream()
                .findFirst()
                .map(u -> u.getId())
                .orElse(null);
    }

    /** 从一条用户消息抽取候选；重复内容不重复入库。 */
    @Transactional
    public int extractAndSave(Long userId, Long conversationId, String text, String sourceMessageId) {
        if (userId == null) {
            return 0;
        }
        int saved = 0;
        for (MemoryCandidate c : extractor.extract(text)) {
            if (repository.existsByUserIdAndTypeAndContent(userId, c.type().name(), c.content())) {
                continue;
            }
            MemoryEntity entity = MemoryEntity.candidate(newPublicId(), userId, conversationId,
                    c.type(), c.content(), c.importance(), c.confidence(), c.sensitive(),
                    sourceMessageId == null ? null : "[\"" + sourceMessageId + "\"]");
            repository.save(entity);
            saved++;
        }
        if (saved > 0) {
            log.info("extracted {} memory candidate(s) conversationId={}", saved, conversationId);
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public List<MemoryView> candidates() {
        Long userId = currentUserId();
        if (userId == null) {
            return List.of();
        }
        return repository.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, MemoryStatus.PENDING.name())
                .stream().map(MemoryView::of).toList();
    }

    @Transactional
    public MemoryView approve(String publicId, String content, Double importance, boolean confirmSensitive) {
        MemoryEntity entity = find(publicId);
        if (!MemoryStatus.PENDING.name().equals(entity.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "只有 PENDING 状态的候选可以被批准");
        }
        if (entity.isSensitive() && !confirmSensitive) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "敏感记忆需要二次确认（confirmSensitive=true）");
        }
        entity.approve(content, importance);
        return MemoryView.of(repository.save(entity));
    }

    @Transactional
    public MemoryView reject(String publicId) {
        MemoryEntity entity = find(publicId);
        if (!MemoryStatus.PENDING.name().equals(entity.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "只有 PENDING 状态的候选可以被拒绝");
        }
        entity.reject();
        return MemoryView.of(repository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<MemoryView> list(String status) {
        Long userId = currentUserId();
        if (userId == null) {
            return List.of();
        }
        String s = status == null || status.isBlank() ? MemoryStatus.ACTIVE.name() : status;
        return repository.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, s)
                .stream().map(MemoryView::of).toList();
    }

    @Transactional(readOnly = true)
    public MemoryView get(String publicId) {
        return MemoryView.of(find(publicId));
    }

    @Transactional
    public MemoryView update(String publicId, String content, Double importance, String type) {
        MemoryEntity entity = find(publicId);
        if (MemoryStatus.DELETED.name().equals(entity.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "已删除的记忆不可修改");
        }
        MemoryType t = null;
        if (type != null && !type.isBlank()) {
            try {
                t = MemoryType.valueOf(type);
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "未知的记忆类型：" + type);
            }
        }
        entity.update(content, importance, t);
        return MemoryView.of(repository.save(entity));
    }

    @Transactional
    public MemoryView disable(String publicId) {
        MemoryEntity entity = find(publicId);
        entity.disable();
        return MemoryView.of(repository.save(entity));
    }

    @Transactional
    public MemoryView enable(String publicId) {
        MemoryEntity entity = find(publicId);
        entity.enable();
        return MemoryView.of(repository.save(entity));
    }

    @Transactional
    public void delete(String publicId) {
        MemoryEntity entity = find(publicId);
        entity.delete();
        repository.save(entity);
        log.info("memory deleted publicId={}", publicId);
    }

    @Transactional(readOnly = true)
    public List<MemoryView> export() {
        Long userId = currentUserId();
        if (userId == null) {
            return List.of();
        }
        return repository.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, MemoryStatus.ACTIVE.name())
                .stream().map(MemoryView::of).toList();
    }

    private MemoryEntity find(String publicId) {
        return repository.findByPublicId(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "记忆不存在"));
    }

    private String newPublicId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 26);
    }
}
