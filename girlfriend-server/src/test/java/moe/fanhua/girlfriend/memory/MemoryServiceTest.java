package moe.fanhua.girlfriend.memory;

import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemoryServiceTest {

    private MemoryRepository repository;
    private MemoryService service;

    @BeforeEach
    void setUp() {
        repository = mock(MemoryRepository.class);
        var resolver = mock(moe.fanhua.girlfriend.conversation.PrimaryUserResolver.class);
        when(resolver.resolve()).thenReturn(java.util.Optional.of(1L));
        service = new MemoryService(repository, new MemoryExtractor(), resolver);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private MemoryEntity pending(boolean sensitive) {
        MemoryEntity e = MemoryEntity.candidate("pid-1", 1L, 1L, MemoryType.FACT,
                "用户偏好 Java", 0.7, 0.6, sensitive, null);
        when(repository.findByPublicId("pid-1")).thenReturn(Optional.of(e));
        return e;
    }

    @Test
    void approveMovesPendingToActive() {
        MemoryEntity e = pending(false);
        MemoryView view = service.approve("pid-1", null, null, false);

        assertThat(view.status()).isEqualTo(MemoryStatus.ACTIVE.name());
        assertThat(e.getContent()).isEqualTo("用户偏好 Java");
    }

    @Test
    void approveWithEditReplacesContent() {
        pending(false);
        MemoryView view = service.approve("pid-1", "用户偏好 Java 21", 0.9, false);

        assertThat(view.content()).isEqualTo("用户偏好 Java 21");
        assertThat(view.importance()).isEqualTo(0.9);
    }

    @Test
    void sensitiveMemoryRequiresExplicitConfirmation() {
        pending(true);

        assertThatThrownBy(() -> service.approve("pid-1", null, null, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("二次确认");
    }

    @Test
    void sensitiveMemoryCanBeApprovedWithConfirmation() {
        pending(true);
        MemoryView view = service.approve("pid-1", null, null, true);
        assertThat(view.status()).isEqualTo(MemoryStatus.ACTIVE.name());
    }

    @Test
    void rejectMovesPendingToRejected() {
        pending(false);
        MemoryView view = service.reject("pid-1");
        assertThat(view.status()).isEqualTo(MemoryStatus.REJECTED.name());
    }

    @Test
    void approvingTwiceIsRejectedAsConflict() {
        pending(false);
        service.approve("pid-1", null, null, false);

        assertThatThrownBy(() -> service.approve("pid-1", null, null, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PENDING");
    }

    @Test
    void deleteMarksDeletedAndDisables() {
        MemoryEntity e = pending(false);
        service.approve("pid-1", null, null, false);
        service.delete("pid-1");

        assertThat(e.getStatus()).isEqualTo(MemoryStatus.DELETED.name());
        assertThat(e.isEnabled()).isFalse();
    }

    @Test
    void deletedMemoryCannotBeUpdated() {
        MemoryEntity e = pending(false);
        e.delete();

        assertThatThrownBy(() -> service.update("pid-1", "新内容", 0.5, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已删除");
    }

    @Test
    void disableThenEnableRestoresActive() {
        pending(false);
        service.approve("pid-1", null, null, false);

        assertThat(service.disable("pid-1").status()).isEqualTo(MemoryStatus.DISABLED.name());
        assertThat(service.enable("pid-1").status()).isEqualTo(MemoryStatus.ACTIVE.name());
    }
}

