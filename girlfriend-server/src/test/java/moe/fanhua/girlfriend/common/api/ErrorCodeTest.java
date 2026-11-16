package moe.fanhua.girlfriend.common.api;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorCodeTest {

    @Test
    void errorCodesHaveStableHttpStatus() {
        assertThat(ErrorCode.OK.status().value()).isEqualTo(200);
        assertThat(ErrorCode.VALIDATION_FAILED.status().value()).isEqualTo(400);
        assertThat(ErrorCode.UNAUTHORIZED.status().value()).isEqualTo(401);
        assertThat(ErrorCode.NOT_FOUND.status().value()).isEqualTo(404);
        assertThat(ErrorCode.INTERNAL_ERROR.status().value()).isEqualTo(500);
    }

    @Test
    void errorCodesAreUnique() {
        long distinct = java.util.Arrays.stream(ErrorCode.values())
                .map(ErrorCode::code)
                .distinct()
                .count();
        assertThat(distinct).isEqualTo(ErrorCode.values().length);
    }

    @Test
    void apiResponseWrapsData() {
        ApiResponse<String> response = ApiResponse.ok("hello");
        assertThat(response.code()).isEqualTo("OK");
        assertThat(response.data()).isEqualTo("hello");
        assertThat(response.message()).isEqualTo("success");
    }
}
