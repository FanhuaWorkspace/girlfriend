package moe.fanhua.girlfriend.system;

import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemConfigControllerTest {

    private SystemConfigService service;
    private SystemConfigController controller;

    @BeforeEach
    void setUp() {
        service = mock(SystemConfigService.class);
        when(service.dailyLimit()).thenReturn(3);
        when(service.quietStart()).thenReturn(LocalTime.of(23, 0));
        when(service.quietEnd()).thenReturn(LocalTime.of(8, 0));
        when(service.globalPaused()).thenReturn(false);
        when(service.get(anyString(), anyString())).thenReturn("true");
        controller = new SystemConfigController(service);
    }

    @Test
    void getReturnsEditableConfigs() {
        Map<String, String> data = controller.get().data();
        assertThat(data).containsEntry(SystemConfigService.PROACTIVE_DAILY_LIMIT, "3");
        assertThat(data).containsEntry(SystemConfigService.PROACTIVE_QUIET_START, "23:00");
        assertThat(data).containsKey(SystemConfigService.PROACTIVE_GLOBAL_PAUSED);
    }

    @Test
    void updateWritesAllowedKey() {
        controller.update(new SystemConfigController.UpdateRequest(
                SystemConfigService.PROACTIVE_DAILY_LIMIT, "9999999"));

        verify(service).put(SystemConfigService.PROACTIVE_DAILY_LIMIT, "9999999");
    }

    @Test
    void rejectsUnknownKey() {
        assertThatThrownBy(() -> controller.update(
                new SystemConfigController.UpdateRequest("db.password", "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不允许修改");
    }

    @Test
    void rejectsInvalidNumber() {
        assertThatThrownBy(() -> controller.update(
                new SystemConfigController.UpdateRequest(SystemConfigService.PROACTIVE_DAILY_LIMIT, "abc")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("整数");
    }

    @Test
    void rejectsInvalidTime() {
        assertThatThrownBy(() -> controller.update(
                new SystemConfigController.UpdateRequest(SystemConfigService.PROACTIVE_QUIET_START, "25:99")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("HH:mm");
    }
}
