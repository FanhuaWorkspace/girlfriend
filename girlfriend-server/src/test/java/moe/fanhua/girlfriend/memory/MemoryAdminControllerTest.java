package moe.fanhua.girlfriend.memory;

import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.conversation.PrimaryUserResolver;
import moe.fanhua.girlfriend.conversation.UserEntity;
import moe.fanhua.girlfriend.conversation.UserRepository;
import moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemoryAdminControllerTest {

    private MemoryRemoteClient client;
    private PrimaryUserResolver resolver;
    private MemoryAdminController controller;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        client = mock(MemoryRemoteClient.class);
        resolver = mock(PrimaryUserResolver.class);
        UserRepository userRepository = mock(UserRepository.class);
        ObjectProvider<MemoryRemoteClient> provider = mock(ObjectProvider.class);

        // 先在 when() 外部把 mock 准备好，避免 Mockito 的 UnfinishedStubbing
        UserEntity user = mock(UserEntity.class);
        when(user.getPublicId()).thenReturn("scope-abc");

        when(provider.getIfAvailable()).thenReturn(client);
        when(resolver.resolve()).thenReturn(Optional.of(2L));
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));

        controller = new MemoryAdminController(provider, resolver, userRepository);
    }

    @Test
    void statsParsesUpstreamJson() {
        when(client.stats()).thenReturn("{\"pending\":2,\"approved\":5}");

        Map<?, ?> data = controller.stats().data();

        assertThat(data.get("pending")).isEqualTo(2);
        assertThat(data.get("approved")).isEqualTo(5);
    }

    @Test
    void recordsUsesServerResolvedScope() {
        when(client.listMemories(eq("scope-abc"), anyString(), anyInt()))
                .thenReturn("{\"items\":[],\"count\":0}");

        controller.records("pending_review", 50);

        verify(client).listMemories("scope-abc", "pending_review", 50);
    }

    @Test
    void approveCallsClient() {
        controller.approve("pid-1", new MemoryAdminController.ReviewRequest("ok"));
        verify(client).approve("scope-abc", "pid-1", "ok");
    }

    @Test
    void missingClientYieldsServiceUnavailable() {
        @SuppressWarnings("unchecked")
        ObjectProvider<MemoryRemoteClient> empty = mock(ObjectProvider.class);
        when(empty.getIfAvailable()).thenReturn(null);
        MemoryAdminController offline = new MemoryAdminController(empty, resolver, mock(UserRepository.class));

        assertThatThrownBy(offline::stats).isInstanceOf(BusinessException.class)
                .hasMessageContaining("未启用");
    }
    @Test
    void purgeRequiresExplicitConfirmation() {
        assertThatThrownBy(() -> controller.purge(new MemoryAdminController.PurgeRequest("")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PURGE");
        assertThatThrownBy(() -> controller.purge(null))
                .isInstanceOf(BusinessException.class);
        verify(client, org.mockito.Mockito.never()).purgeAll(anyString(), anyString());
    }

    @Test
    void purgeRunsWithConfirmation() {
        when(client.purgeAll("scope-abc", "PURGE")).thenReturn("{\"purged\":3}");

        Map<?, ?> result = controller.purge(new MemoryAdminController.PurgeRequest("PURGE")).data();

        assertThat(result.get("purged")).isEqualTo(3);
        verify(client).purgeAll("scope-abc", "PURGE");
    }
}
