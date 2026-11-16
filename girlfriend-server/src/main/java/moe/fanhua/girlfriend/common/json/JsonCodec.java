package moe.fanhua.girlfriend.common.json;

import tools.jackson.databind.json.JsonMapper;

/**
 * 极薄的 JSON 封装。统一使用 Spring Boot 4 默认的 Jackson 3（tools.jackson）。
 */
public final class JsonCodec {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private JsonCodec() {
    }

    public static String write(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    public static <T> T read(String json, Class<T> type) {
        return MAPPER.readValue(json, type);
    }
}
