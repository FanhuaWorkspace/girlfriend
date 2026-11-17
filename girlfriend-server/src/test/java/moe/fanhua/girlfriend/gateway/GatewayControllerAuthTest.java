package moe.fanhua.girlfriend.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GatewayControllerAuthTest {

    private static final String BODY = "{\"post_type\":\"message\"}";

    private GatewayController controller;

    @BeforeEach
    void setUp() {
        controller = new GatewayController(
                mock(OneBotEventParser.class), mock(GatewayOrchestrator.class), mock(MessagingGateway.class));
        ReflectionTestUtils.setField(controller, "secret", "s3cr3t");
        ReflectionTestUtils.setField(controller, "onebotToken", "tok3n");
    }

    @Test
    void acceptsCustomSecretHeader() {
        assertThat(controller.isAuthorized("s3cr3t", null, null, BODY)).isTrue();
    }

    @Test
    void acceptsOneBotBearerToken() {
        assertThat(controller.isAuthorized(null, "Bearer tok3n", null, BODY)).isTrue();
    }

    @Test
    void acceptsOneBotSignature() throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec("s3cr3t".getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        String signature = "sha1=" + HexFormat.of().formatHex(mac.doFinal(BODY.getBytes(StandardCharsets.UTF_8)));

        assertThat(controller.isAuthorized(null, null, signature, BODY)).isTrue();
    }

    @Test
    void rejectsWrongSignature() {
        assertThat(controller.isAuthorized(null, null, "sha1=deadbeef", BODY)).isFalse();
    }

    @Test
    void rejectsWrongSecret() {
        assertThat(controller.isAuthorized("wrong", "Bearer wrong", null, BODY)).isFalse();
        assertThat(controller.isAuthorized(null, null, null, BODY)).isFalse();
    }

    @Test
    void allowsWhenNothingConfigured() {
        ReflectionTestUtils.setField(controller, "secret", "");
        ReflectionTestUtils.setField(controller, "onebotToken", "");
        assertThat(controller.isAuthorized(null, null, null, BODY)).isTrue();
    }
}
