package moe.fanhua.girlfriend.proactive;

import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.system.SystemConfigService;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 主动任务管理。
 */
@Service
public class ProactiveService {

    private final ScheduledTaskRepository taskRepository;
    private final ScheduledTaskLogRepository logRepository;
    private final moe.fanhua.girlfriend.conversation.PrimaryUserResolver primaryUserResolver;
    private final SystemConfigService configService;

    public ProactiveService(ScheduledTaskRepository taskRepository,
                            ScheduledTaskLogRepository logRepository,
                            moe.fanhua.girlfriend.conversation.PrimaryUserResolver primaryUserResolver,
                            SystemConfigService configService) {
        this.taskRepository = taskRepository;
        this.logRepository = logRepository;
        this.primaryUserResolver = primaryUserResolver;
        this.configService = configService;
    }

    @Transactional(readOnly = true)
    public Long currentUserId() {
        return primaryUserResolver.resolve().orElse(null);
    }

    @Transactional(readOnly = true)
    public List<TaskView> list() {
        Long userId = currentUserId();
        if (userId == null) {
            return List.of();
        }
        return taskRepository.findByUserIdOrderByIdDesc(userId).stream().map(TaskView::of).toList();
    }

    @Transactional
    public TaskView create(String type, String cronExpr, Instant runAt, String timezone, String template) {
        return create(type, cronExpr, runAt, timezone, template, "TEMPLATE", null);
    }

    @Transactional
    public TaskView create(String type, String cronExpr, Instant runAt, String timezone, String template,
                           String generationMode, String aiPrompt) {
        Long userId = currentUserId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.CONFLICT, "还没有任何用户，无法创建任务");
        }
        if (template == null || template.isBlank() || template.length() > 500) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "messageTemplate 必填且不超过 500 字（AI 模式下作为兜底）");
        }
        String mode = normalizeMode(generationMode);
        if (aiPrompt != null && aiPrompt.length() > 255) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "aiPrompt 不超过 255 字");
        }
        TaskType taskType = parseType(type);
        String zone = timezone == null || timezone.isBlank() ? "Asia/Shanghai" : timezone;
        Instant next;

        if (taskType == TaskType.ONCE) {
            if (runAt == null) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "ONCE 任务必须提供 runAt");
            }
            if (runAt.isBefore(Instant.now())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "runAt 不能早于当前时间");
            }
            next = runAt;
            cronExpr = null;
        } else {
            if (cronExpr == null || cronExpr.isBlank()) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "循环任务必须提供 cronExpr");
            }
            next = computeNext(cronExpr, zone, Instant.now());
            if (next == null) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "cron 表达式不会再触发：" + cronExpr);
            }
            runAt = null;
        }

        ScheduledTaskEntity entity = ScheduledTaskEntity.create(
                newPublicId(), userId, taskType, cronExpr, runAt, zone, template, mode, aiPrompt, next);
        return TaskView.of(taskRepository.save(entity));
    }

    @Transactional
    public TaskView update(String publicId, String cronExpr, String template) {
        return update(publicId, cronExpr, template, null, null, null);
    }

    @Transactional
    public TaskView update(String publicId, String cronExpr, String template,
                           String generationMode, String aiPrompt, Boolean paused) {
        ScheduledTaskEntity task = find(publicId);
        if (template != null && !template.isBlank()) {
            if (template.length() > 500) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "messageTemplate 不超过 500 字");
            }
            task.setTemplate(template);
        }
        if (generationMode != null && !generationMode.isBlank()) {
            task.setGenerationMode(normalizeMode(generationMode));
        }
        if (aiPrompt != null) {
            if (aiPrompt.length() > 255) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "aiPrompt 不超过 255 字");
            }
            task.setAiPrompt(aiPrompt);
        }
        if (paused != null) {
            if (paused) {
                task.pause();
            } else if (task.getNextRunAt() != null) {
                task.resume();
            }
        }
        if (cronExpr != null && !cronExpr.isBlank()) {
            Instant next = computeNext(cronExpr, task.getTimezone(), Instant.now());
            if (next == null) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "cron 表达式不会再触发");
            }
            task.setCronExpr(cronExpr);
            task.setNextRunAt(next);
        }
        return TaskView.of(taskRepository.save(task));
    }

    private String normalizeMode(String generationMode) {
        if (generationMode == null || generationMode.isBlank()) {
            return "TEMPLATE";
        }
        String mode = generationMode.trim().toUpperCase();
        if (!"TEMPLATE".equals(mode) && !"AI".equals(mode)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "generationMode 只能是 TEMPLATE 或 AI");
        }
        return mode;
    }

    @Transactional
    public TaskView pause(String publicId) {
        ScheduledTaskEntity task = find(publicId);
        task.pause();
        return TaskView.of(taskRepository.save(task));
    }

    @Transactional
    public TaskView resume(String publicId) {
        ScheduledTaskEntity task = find(publicId);
        if (task.getNextRunAt() == null) {
            throw new BusinessException(ErrorCode.CONFLICT, "任务没有下一次执行时间，无法恢复");
        }
        task.resume();
        return TaskView.of(taskRepository.save(task));
    }

    @Transactional
    public void delete(String publicId) {
        taskRepository.delete(find(publicId));
    }

    @Transactional(readOnly = true)
    public List<LogView> logs(String publicId) {
        ScheduledTaskEntity task = find(publicId);
        return logRepository.findTop50ByTaskIdOrderByIdDesc(task.getId()).stream()
                .map(l -> new LogView(l.getScheduledAt(), l.getStatus(), l.getReason(), l.getCreatedAt()))
                .toList();
    }

    @Transactional
    public void setGlobalPaused(boolean paused) {
        configService.put(SystemConfigService.PROACTIVE_GLOBAL_PAUSED, Boolean.toString(paused));
    }

    @Transactional(readOnly = true)
    public boolean globalPaused() {
        return configService.globalPaused();
    }

    public record LogView(Instant scheduledAt, String status, String reason, Instant createdAt) {
    }

    private TaskType parseType(String type) {
        try {
            return TaskType.valueOf(type == null ? "DAILY" : type.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "未知任务类型：" + type);
        }
    }

    private Instant computeNext(String cronExpr, String zone, Instant now) {
        try {
            CronExpression cron = CronExpression.parse(cronExpr);
            ZonedDateTime next = cron.next(now.atZone(ZoneId.of(zone)));
            return next == null ? null : next.toInstant();
        } catch (RuntimeException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "cron 表达式无效：" + cronExpr);
        }
    }

    private ScheduledTaskEntity find(String publicId) {
        return taskRepository.findByPublicId(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "任务不存在"));
    }

    private String newPublicId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 26);
    }
}
