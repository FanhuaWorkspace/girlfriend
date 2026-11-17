package moe.fanhua.girlfriend.system;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemConfigServiceTest {

    private SystemConfigRepository repository;
    private SystemConfigService service;

    @BeforeEach
    void setUp() {
        repository = mock(SystemConfigRepository.class);
        service = new SystemConfigService(repository);
    }

    @Test
    void fallsBackToDefaultWhenMissing() {
        when(repository.findByConfigKey(anyString())).thenReturn(Optional.empty());

        assertThat(service.dailyLimit()).isEqualTo(3);
        assertThat(service.globalPaused()).isFalse();
        assertThat(service.quietStart()).isEqualTo(java.time.LocalTime.of(23, 0));
        assertThat(service.quietEnd()).isEqualTo(java.time.LocalTime.of(8, 0));
    }

    @Test
    void putUpdatesExistingRow() {
        SystemConfigEntity existing = SystemConfigEntity.create(
                SystemConfigService.PROACTIVE_GLOBAL_PAUSED, "false", "BOOLEAN");
        when(repository.findByConfigKey(SystemConfigService.PROACTIVE_GLOBAL_PAUSED))
                .thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.put(SystemConfigService.PROACTIVE_GLOBAL_PAUSED, "true");

        assertThat(existing.getConfigValue()).isEqualTo("true");
        verify(repository).save(existing);
    }

    @Test
    void putInsertsWhenRowMissing() {
        when(repository.findByConfigKey(SystemConfigService.PROACTIVE_GLOBAL_PAUSED))
                .thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.put(SystemConfigService.PROACTIVE_GLOBAL_PAUSED, "true");

        verify(repository).save(any());
        verify(repository, never()).delete(any());
    }
}
