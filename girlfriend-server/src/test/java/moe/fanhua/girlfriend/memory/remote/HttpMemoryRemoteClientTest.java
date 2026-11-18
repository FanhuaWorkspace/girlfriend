package moe.fanhua.girlfriend.memory.remote;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpMemoryRemoteClientTest {

    private HttpServer server;
    private MemoryRemoteProperties props;
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private final AtomicReference<String> lastScope = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/memories/search", exchange -> {
            lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastScope.set(exchange.getRequestHeaders().getFirst("X-Scope-Id"));
            byte[] body = """
                    {"code":"OK","message":"success","data":{"items":[
                      {"publicId":"m1","content":"用户在学 Rust","category":"FACT"},
                      {"publicId":"m2","content":"用户喜欢美式咖啡","category":"PREFERENCE"}
                    ],"count":2}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.createContext("/v1/memories/extract", exchange -> {
            byte[] body = "{\"extracted\":1}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();

        props = new MemoryRemoteProperties();
        props.setEnabled(true);
        props.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.setToken("test-token");
        props.setTimeoutMs(2000);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void searchReturnsMemoryContents() {
        HttpMemoryRemoteClient client = new HttpMemoryRemoteClient(props);

        List<String> memories = client.search("scope-1", "他在学什么", 5);

        assertThat(memories).containsExactly("用户在学 Rust", "用户喜欢美式咖啡");
        assertThat(lastAuth.get()).isEqualTo("Bearer test-token");
        assertThat(lastScope.get()).isEqualTo("scope-1");
    }

    @Test
    void searchThrowsOnServerError() {
        HttpMemoryRemoteClient client = new HttpMemoryRemoteClient(props);
        server.removeContext("/v1/memories/search");
        server.createContext("/v1/memories/search", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });

        assertThatThrownBy(() -> client.search("scope-1", "q", 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("503");
    }

    @Test
    void extractThrowsWhenServiceFails() {
        HttpMemoryRemoteClient client = new HttpMemoryRemoteClient(props);

        assertThatThrownBy(() -> client.extract("scope-1", 1L, "conv-1", 42L, "我最近在学 Rust"))
                .isInstanceOf(IllegalStateException.class);
    }
}
