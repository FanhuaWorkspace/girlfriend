package moe.fanhua.girlfriend.proactive;

import moe.fanhua.girlfriend.conversation.UserEntity;
import moe.fanhua.girlfriend.conversation.UserRepository;
import moe.fanhua.girlfriend.gateway.MessagingGateway;
import moe.fanhua.girlfriend.gateway.OutboundMessage;
import moe.fanhua.girlfriend.gateway.SendResult;
import moe.fanhua.girlfriend.system.SystemConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * 主动消息调度器。
 *
 * 每 30 秒扫描一次到期任务，执行前依次检查：全局暂停 → 静默时段 → 每日上限 → 幂等。
 * 所有检查结果都写 scheduled_task_logs（SENT / FAILED / SKIPPED + 原因）。
 */
@Component
public class ProactiveScheduler {

    private static final Logger log = LoggerFactory.getLogger(ProactiveScheduler.class);
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private final ScheduledTaskRepository taskRepository;
    private final ScheduledTaskLogRepository logRepository;
    private final UserRepository userRepository;
    private final MessagingGateway gateway;
    private final SystemConfigService configService;
    private final ProactiveMessageGenerator messageGenerator;
    private final moe.fanhua.girlfriend.conversation.ConversationService conversationService;

    @Value("${app.proactive.max-retries:3}")
    private int maxRetries;

    @Value("${app.gateway.onebot.self-id:}")
    private String selfId;

    public ProactiveScheduler(ScheduledTaskRepository taskRepository,
                              ScheduledTaskLogRepository logRepository,
                              UserRepository userRepository,
                              MessagingGateway gateway,
                              SystemConfigService configService,
                              ProactiveMessageGenerator messageGenerator,
                              moe.fanhua.girlfriend.conversation.ConversationService conversationService) {
        this.taskRepository = taskRepository;
        this.logRepository = logRepository;
        this.userRepository = userRepository;
        this.gateway = gateway;
        this.configService = configService;
        this.messageGenerator = messageGenerator;
        this.conversationService = conversationService;
    }

    @Scheduled(fixedDelayString = "${app.proactive.scan-interval-ms:30000}", initialDelay = 20000)
    @Transactional
    public void scan() {
        Instant now = Instant.now();
        List<ScheduledTaskEntity> due = taskRepository
                .findByEnabledTrueAndPausedFalseAndNextRunAtLessThanEqualOrderByNextRunAtAsc(now);
        for (ScheduledTaskEntity task : due) {
            try {
                execute(task, now);
            } catch (RuntimeException ex) {
                log.error("proactive task failed taskId={} error={}", task.getId(), ex.getMessage());
            }
        }
    }

    void execute(ScheduledTaskEntity task, Instant now) {
        Instant scheduledAt = task.getNextRunAt();
        if (scheduledAt == null) {
            return;
        }
        // 幂等：同一任务同一计划时间只执行一次
        if (logRepository.existsByTaskIdAndScheduledAt(task.getId(), scheduledAt)) {
            advance(task, scheduledAt);
            return;
        }

        ZoneId zone = safeZone(task.getTimezone());

        if (configService.globalPaused()) {
            logRepository.save(ScheduledTaskLogEntity.of(task.getId(), scheduledAt, "SKIPPED", "GLOBAL_PAUSED", null));
            advance(task, scheduledAt);
            return;
        }

        if (inQuietHours(now, zone)) {
            logRepository.save(ScheduledTaskLogEntity.of(task.getId(), scheduledAt, "SKIPPED", "QUIET_HOURS", null));
            advance(task, scheduledAt);
            return;
        }

        if (sentToday(zone) >= configService.dailyLimit()) {
            logRepository.save(ScheduledTaskLogEntity.of(task.getId(), scheduledAt, "SKIPPED", "DAILY_LIMIT", null));
            advance(task, scheduledAt);
            return;
        }

        UserEntity user = userRepository.findById(task.getUserId()).orElse(null);
        if (user == null) {
            logRepository.save(ScheduledTaskLogEntity.of(task.getId(), scheduledAt, "SKIPPED", "NO_USER", null));
            advance(task, scheduledAt);
            return;
        }
        // 防御：收件人不能是机器人自己（曾因调试数据把任务挂到自号上，导致"发送成功"但用户收不到）
        if (selfId != null && !selfId.isBlank() && selfId.trim().equals(user.getExternalId())) {
            logRepository.save(ScheduledTaskLogEntity.of(
                    task.getId(), scheduledAt, "SKIPPED", "SELF_RECIPIENT", null));
            advance(task, scheduledAt);
            return;
        }

        String text = task.getMessageTemplate();
        String note = null;
        if (task.isAiGenerated()) {
            String generated = messageGenerator.generate(task.getUserId(), task.getAiPrompt());
            if (generated != null && !generated.isBlank()) {
                text = generated;
                note = "AI_GENERATED";
            } else {
                // 生成失败也要发出去：回退到模板，并在日志里标注
                note = "AI_FALLBACK_TEMPLATE";
            }
        }
        if (text == null || text.isBlank()) {
            logRepository.save(ScheduledTaskLogEntity.of(task.getId(), scheduledAt, "SKIPPED", "NO_CONTENT", null));
            advance(task, scheduledAt);
            return;
        }

        SendResult result = sendWithRetry(user.getExternalId(), text);
        if (result.success()) {
            logRepository.save(ScheduledTaskLogEntity.of(task.getId(), scheduledAt, "SENT", note, null));
            // 主动消息也写入对话历史，保证下一轮上下文连贯
            try {
                java.util.Map<String, Object> meta = new java.util.LinkedHashMap<>();
                meta.put("proactive", true);
                meta.put("taskId", task.getPublicId());
                meta.put("generationMode", task.getGenerationMode());
                conversationService.recordAssistantMessage(task.getUserId(), text,
                        moe.fanhua.girlfriend.common.json.JsonCodec.write(meta));
            } catch (RuntimeException ex) {
                log.warn("record proactive message failed taskId={} error={}", task.getId(), ex.getMessage());
            }
        } else {
            logRepository.save(ScheduledTaskLogEntity.of(
                    task.getId(), scheduledAt, "FAILED", trim(result.errorCode()), null));
        }
        task.markRun(now);
        advance(task, scheduledAt);    }

    private SendResult sendWithRetry(String recipient, String text) {
        SendResult result = null;
        for (int attempt = 1; attempt <= Math.max(1, maxRetries); attempt++) {
            result = gateway.send(new OutboundMessage("QQ", recipient, text));
            if (result.success()) {
                return result;
            }
            sleep(1000L * attempt);
        }
        return result == null ? SendResult.failed("UNKNOWN", "no attempt") : result;
    }

    boolean inQuietHours(Instant now, ZoneId zone) {
        LocalTime time = now.atZone(zone).toLocalTime();
        LocalTime start = configService.quietStart();
        LocalTime end = configService.quietEnd();
        if (start.equals(end)) {
            return false;
        }
        boolean crossesMidnight = start.isAfter(end);
        if (crossesMidnight) {
            return !time.isBefore(start) || time.isBefore(end);
        }
        return !time.isBefore(start) && time.isBefore(end);
    }

    long sentToday(ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        Instant since = today.atStartOfDay(zone).toInstant();
        return logRepository.countByStatusAndCreatedAtGreaterThanEqual("SENT", since);
    }

    private void advance(ScheduledTaskEntity task, Instant scheduledAt) {
        if (task.getType() == TaskType.ONCE) {
            task.complete();
            taskRepository.save(task);
            return;
        }
        Instant next = nextRun(task, scheduledAt);
        task.setNextRunAt(next);
        taskRepository.save(task);
    }

    Instant nextRun(ScheduledTaskEntity task, Instant after) {
        if (task.getCronExpr() == null || task.getCronExpr().isBlank()) {
            return after.plusSeconds(86400);
        }
        try {
            CronExpression cron = CronExpression.parse(task.getCronExpr());
            ZonedDateTime base = after.atZone(safeZone(task.getTimezone()));
            ZonedDateTime next = cron.next(base);
            return next == null ? null : next.toInstant();
        } catch (RuntimeException ex) {
            log.warn("invalid cron expr '{}', fallback +1d", task.getCronExpr());
            return after.plusSeconds(86400);
        }
    }

    private ZoneId safeZone(String timezone) {
        try {
            return timezone == null || timezone.isBlank() ? DEFAULT_ZONE : ZoneId.of(timezone);
        } catch (RuntimeException ex) {
            return DEFAULT_ZONE;
        }
    }

    private String trim(String value) {
        return value == null ? null : value.substring(0, Math.min(255, value.length()));
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
