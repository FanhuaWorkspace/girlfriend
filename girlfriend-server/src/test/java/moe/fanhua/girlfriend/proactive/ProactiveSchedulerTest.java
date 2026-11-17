package moe.fanhua.girlfriend.proactive;

import moe.fanhua.girlfriend.conversation.UserEntity;
import moe.fanhua.girlfriend.conversation.UserRepository;
import moe.fanhua.girlfriend.gateway.MessagingGateway;
import moe.fanhua.girlfriend.gateway.OutboundMessage;
import moe.fanhua.girlfriend.gateway.SendResult;
import moe.fanhua.girlfriend.system.SystemConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProactiveSchedulerTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private ScheduledTaskRepository taskRepository;
    private ScheduledTaskLogRepository logRepository;
    private UserRepository userRepository;
    private MessagingGateway gateway;
    private SystemConfigService configService;
    private ProactiveMessageGenerator messageGenerator;
    private moe.fanhua.girlfriend.conversation.ConversationService conversationService;
    private ProactiveScheduler scheduler;

    @BeforeEach
    void setUp() {
        taskRepository = mock(ScheduledTaskRepository.class);
        logRepository = mock(ScheduledTaskLogRepository.class);
        userRepository = mock(UserRepository.class);
        gateway = mock(MessagingGateway.class);
        configService = mock(SystemConfigService.class);
        messageGenerator = mock(ProactiveMessageGenerator.class);
        conversationService = mock(moe.fanhua.girlfriend.conversation.ConversationService.class);

        scheduler = new ProactiveScheduler(taskRepository, logRepository, userRepository, gateway,
                configService, messageGenerator, conversationService);
        ReflectionTestUtils.setField(scheduler, "maxRetries", 1);
        ReflectionTestUtils.setField(scheduler, "selfId", "2142954009");

        when(configService.globalPaused()).thenReturn(false);
        when(configService.dailyLimit()).thenReturn(3);
        when(configService.quietStart()).thenReturn(LocalTime.of(23, 0));
        when(configService.quietEnd()).thenReturn(LocalTime.of(8, 0));
        when(logRepository.countByStatusAndCreatedAtGreaterThanEqual(anyString(), any())).thenReturn(0L);
        when(logRepository.existsByTaskIdAndScheduledAt(any(), any())).thenReturn(false);
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        UserEntity user = mock(UserEntity.class);
        when(user.getExternalId()).thenReturn("1541523162");
        when(userRepository.findById(anyLong())).thenReturn(Optional.of(user));
    }

    private ScheduledTaskEntity task(TaskType type) {
        return ScheduledTaskEntity.create("pid-1", 1L, type, "0 0 9 * * *", null,
                "Asia/Shanghai", "早上好", Instant.now().minusSeconds(60));
    }

    @Test
    void quietHoursAcrossMidnight() {
        Instant at2am = Instant.parse("2026-11-17T18:00:00Z"); // 上海 02:00
        Instant atNoon = Instant.parse("2026-11-17T04:00:00Z"); // 上海 12:00

        assertThat(scheduler.inQuietHours(at2am, ZONE)).isTrue();
        assertThat(scheduler.inQuietHours(atNoon, ZONE)).isFalse();
    }

    @Test
    void sendsAndLogsSent() {
        ProactiveScheduler spyScheduler = spy(scheduler);
        org.mockito.Mockito.doReturn(false).when(spyScheduler).inQuietHours(any(), any());
        when(gateway.send(any())).thenReturn(SendResult.ok());

        spyScheduler.execute(task(TaskType.DAILY), Instant.now());

        verify(gateway).send(any());
        ArgumentCaptor<ScheduledTaskLogEntity> captor = ArgumentCaptor.forClass(ScheduledTaskLogEntity.class);
        verify(logRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("SENT");
    }

    @Test
    void skippedWhenDailyLimitReached() {
        ProactiveScheduler spyScheduler = spy(scheduler);
        org.mockito.Mockito.doReturn(false).when(spyScheduler).inQuietHours(any(), any());
        when(logRepository.countByStatusAndCreatedAtGreaterThanEqual(anyString(), any())).thenReturn(3L);

        spyScheduler.execute(task(TaskType.DAILY), Instant.now());

        verify(gateway, never()).send(any());
        ArgumentCaptor<ScheduledTaskLogEntity> captor = ArgumentCaptor.forClass(ScheduledTaskLogEntity.class);
        verify(logRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("SKIPPED");
        assertThat(captor.getValue().getReason()).isEqualTo("DAILY_LIMIT");
    }

    @Test
    void skippedWhenGlobalPaused() {
        when(configService.globalPaused()).thenReturn(true);

        scheduler.execute(task(TaskType.DAILY), Instant.now());

        verify(gateway, never()).send(any());
        ArgumentCaptor<ScheduledTaskLogEntity> captor = ArgumentCaptor.forClass(ScheduledTaskLogEntity.class);
        verify(logRepository).save(captor.capture());
        assertThat(captor.getValue().getReason()).isEqualTo("GLOBAL_PAUSED");
    }

    @Test
    void duplicateSlotIsNotExecutedTwice() {
        when(logRepository.existsByTaskIdAndScheduledAt(any(), any())).thenReturn(true);

        scheduler.execute(task(TaskType.DAILY), Instant.now());

        verify(gateway, never()).send(any());
        verify(logRepository, never()).save(any());
    }

    @Test
    void onceTaskCompletesAfterRun() {
        ProactiveScheduler spyScheduler = spy(scheduler);
        org.mockito.Mockito.doReturn(false).when(spyScheduler).inQuietHours(any(), any());
        when(gateway.send(any())).thenReturn(SendResult.ok());

        ScheduledTaskEntity once = task(TaskType.ONCE);
        spyScheduler.execute(once, Instant.now());

        assertThat(once.isEnabled()).isFalse();
        assertThat(once.getNextRunAt()).isNull();
    }

    @Test
    void cronComputesNextOccurrence() {
        ScheduledTaskEntity daily = task(TaskType.DAILY);
        Instant after = Instant.parse("2026-11-17T00:30:00Z"); // 上海 08:30，下次 09:00

        Instant next = scheduler.nextRun(daily, after);

        assertThat(next).isEqualTo(Instant.parse("2026-11-17T01:00:00Z"));
    }

    @Test
    void sendFailureIsLoggedAsFailed() {
        ProactiveScheduler spyScheduler = spy(scheduler);
        org.mockito.Mockito.doReturn(false).when(spyScheduler).inQuietHours(any(), any());
        when(gateway.send(any())).thenReturn(SendResult.failed("SEND_FAILED", "boom"));

        spyScheduler.execute(task(TaskType.DAILY), Instant.now());

        ArgumentCaptor<ScheduledTaskLogEntity> captor = ArgumentCaptor.forClass(ScheduledTaskLogEntity.class);
        verify(logRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("FAILED");
    }

    @Test
    void selfRecipientIsSkipped() {        UserEntity botUser = mock(UserEntity.class);
        when(botUser.getExternalId()).thenReturn("2142954009");
        when(userRepository.findById(anyLong())).thenReturn(Optional.of(botUser));

        ProactiveScheduler spyScheduler = spy(scheduler);
        org.mockito.Mockito.doReturn(false).when(spyScheduler).inQuietHours(any(), any());

        spyScheduler.execute(task(TaskType.DAILY), Instant.now());

        verify(gateway, never()).send(any());
        ArgumentCaptor<ScheduledTaskLogEntity> captor = ArgumentCaptor.forClass(ScheduledTaskLogEntity.class);
        verify(logRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("SKIPPED");
        assertThat(captor.getValue().getReason()).isEqualTo("SELF_RECIPIENT");
    }

    private ScheduledTaskEntity aiTask() {
        return ScheduledTaskEntity.create("pid-ai", 1L, TaskType.DAILY, "0 0 9 * * *",
                null, "Asia/Shanghai", "兜底模板", "AI", "关心一下对方", Instant.now().minusSeconds(60));
    }

    @Test
    void aiModeUsesGeneratedText() {
        ProactiveScheduler spyScheduler = spy(scheduler);
        org.mockito.Mockito.doReturn(false).when(spyScheduler).inQuietHours(any(), any());
        when(gateway.send(any())).thenReturn(SendResult.ok());
        when(messageGenerator.generate(anyLong(), any())).thenReturn("嘿，最近怎么样？");

        spyScheduler.execute(aiTask(), Instant.now());

        ArgumentCaptor<OutboundMessage> sent = ArgumentCaptor.forClass(OutboundMessage.class);
        verify(gateway).send(sent.capture());
        assertThat(sent.getValue().text()).isEqualTo("嘿，最近怎么样？");

        ArgumentCaptor<ScheduledTaskLogEntity> captor = ArgumentCaptor.forClass(ScheduledTaskLogEntity.class);
        verify(logRepository).save(captor.capture());
        assertThat(captor.getValue().getReason()).isEqualTo("AI_GENERATED");
    }

    @Test
    void aiFailureFallsBackToTemplate() {
        ProactiveScheduler spyScheduler = spy(scheduler);
        org.mockito.Mockito.doReturn(false).when(spyScheduler).inQuietHours(any(), any());
        when(gateway.send(any())).thenReturn(SendResult.ok());
        when(messageGenerator.generate(anyLong(), any())).thenReturn(null);

        spyScheduler.execute(aiTask(), Instant.now());

        ArgumentCaptor<OutboundMessage> sent = ArgumentCaptor.forClass(OutboundMessage.class);
        verify(gateway).send(sent.capture());
        assertThat(sent.getValue().text()).isEqualTo("兜底模板");

        ArgumentCaptor<ScheduledTaskLogEntity> captor = ArgumentCaptor.forClass(ScheduledTaskLogEntity.class);
        verify(logRepository).save(captor.capture());
        assertThat(captor.getValue().getReason()).isEqualTo("AI_FALLBACK_TEMPLATE");
    }

    @Test
    void scanProcessesDueTasks() {                when(gateway.send(any())).thenReturn(SendResult.ok());
        when(taskRepository
                .findByEnabledTrueAndPausedFalseAndNextRunAtLessThanEqualOrderByNextRunAtAsc(any()))
                .thenReturn(List.of(task(TaskType.DAILY)));

        scheduler.scan();

        verify(taskRepository).findByEnabledTrueAndPausedFalseAndNextRunAtLessThanEqualOrderByNextRunAtAsc(any());
    }
}



