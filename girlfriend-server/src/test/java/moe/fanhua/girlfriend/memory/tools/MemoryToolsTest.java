package moe.fanhua.girlfriend.memory.tools;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryToolsTest {

    @Test
    void parsesToolCallsFromModelResponse() {
        String json = """
                {"choices":[{"message":{"role":"assistant","content":"我先查一下。",
                  "tool_calls":[
                    {"id":"call_1","type":"function","function":{"name":"search_memory","arguments":"{\\"query\\":\\"Rust\\"}"}},
                    {"id":"call_2","type":"function","function":{"name":"get_memory_timeline","arguments":"{\\"publicId\\":\\"abc\\"}"}}
                  ]}}]}
                """;

        List<ToolCall> calls = MemoryTools.parseToolCalls(json);

        assertThat(calls).hasSize(2);
        assertThat(calls.getFirst().name()).isEqualTo("search_memory");
        assertThat(calls.getFirst().arguments()).contains("Rust");
        assertThat(calls.get(1).name()).isEqualTo("get_memory_timeline");
    }

    @Test
    void returnsEmptyWhenNoToolCalls() {
        String json = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"你好\"}}]}";
        assertThat(MemoryTools.parseToolCalls(json)).isEmpty();
    }

    @Test
    void returnsEmptyOnMalformedJson() {
        assertThat(MemoryTools.parseToolCalls("not-json")).isEmpty();
    }
}
