package moe.fanhua.girlfriend.memory.tools;

import moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemoryToolExecutorTest {

    private final MemoryRemoteClient client = mock(MemoryRemoteClient.class);
    private final MemoryToolExecutor executor = new MemoryToolExecutor(client);
    private final ToolContext ctx = ToolContext.of("scope-1", 42L, "conv-1");

    @Test
    void searchUsesServerSideScopeNotModelValue() {
        when(client.search(eq("scope-1"), eq("Rust"), anyInt())).thenReturn(List.of("用户在学 Rust"));

        String result = executor.execute(new ToolCall("search_memory",
                "{\"query\":\"Rust\",\"scopeId\":\"attacker-scope\"}"), ctx);

        assertThat(result).contains("用户在学 Rust");
        verify(client).search(eq("scope-1"), eq("Rust"), anyInt());
        verify(client, never()).search(eq("attacker-scope"), anyString(), anyInt());
    }

    @Test
    void deleteIsRejectedWithoutExplicitAuthorization() {
        String result = executor.execute(new ToolCall("delete_memory", "{\"publicId\":\"abc\"}"), ctx);

        assertThat(result).contains("拒绝执行");
        verify(client, never()).delete(anyString(), anyString());
    }

    @Test
    void deleteRunsWhenAuthorizationGranted() {
        ToolContext authorized = new ToolContext("scope-1", 42L, "conv-1", true);

        String result = executor.execute(new ToolCall("delete_memory", "{\"publicId\":\"abc\"}"), authorized);

        assertThat(result).contains("deleted");
        verify(client).delete("scope-1", "abc");
    }

    @Test
    void missingQueryReturnsParameterError() {
        String result = executor.execute(new ToolCall("search_memory", "{}"), ctx);
        assertThat(result).contains("query");
    }

    @Test
    void unknownToolReturnsMessage() {
        assertThat(executor.execute(new ToolCall("drop_table", "{}"), ctx)).contains("未知工具");
    }

    @Test
    void clientFailureIsSwallowed() {
        when(client.search(anyString(), anyString(), anyInt())).thenThrow(new IllegalStateException("boom"));

        String result = executor.execute(new ToolCall("search_memory", "{\"query\":\"x\"}"), ctx);

        assertThat(result).contains("工具执行失败");
    }
}
