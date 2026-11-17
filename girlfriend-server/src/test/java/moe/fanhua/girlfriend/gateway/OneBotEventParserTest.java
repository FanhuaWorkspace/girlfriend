package moe.fanhua.girlfriend.gateway;

import moe.fanhua.girlfriend.conversation.InboundMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class OneBotEventParserTest {

    private final OneBotEventParser parser = new OneBotEventParser();

    @Test
    void parsesPrivateTextMessage() {
        Map<String, Object> event = Map.of(
                "post_type", "message",
                "message_type", "private",
                "message_id", 1001,
                "user_id", 2142954009L,
                "message", "在吗",
                "sender", Map.of("nickname", "fan"),
                "time", 1794825557);

        Optional<InboundMessage> parsed = parser.parse(event);

        assertThat(parsed).isPresent();
        assertThat(parsed.get().externalId()).isEqualTo("1001");
        assertThat(parsed.get().senderId()).isEqualTo("2142954009");
        assertThat(parsed.get().text()).isEqualTo("在吗");
        assertThat(parsed.get().channel()).isEqualTo("QQ");
    }

    @Test
    void parsesArrayMessageSegments() {
        Map<String, Object> event = Map.of(
                "post_type", "message",
                "message_type", "private",
                "message_id", 1002,
                "user_id", 2142954009L,
                "message", List.of(
                        Map.of("type", "text", "data", Map.of("text", "你好")),
                        Map.of("type", "face", "data", Map.of("id", "1")),
                        Map.of("type", "text", "data", Map.of("text", "呀"))));

        assertThat(parser.parse(event)).isPresent()
                .get().extracting(InboundMessage::text).isEqualTo("你好呀");
    }

    @Test
    void stripsCqCodesFromStringMessage() {
        Map<String, Object> event = Map.of(
                "post_type", "message",
                "message_type", "private",
                "message_id", 1003,
                "user_id", 1L,
                "message", "[CQ:image,file=abc.jpg]看图");

        assertThat(parser.parse(event)).isPresent()
                .get().extracting(InboundMessage::text).isEqualTo("看图");
    }

    @Test
    void ignoresGroupMessages() {
        Map<String, Object> event = Map.of(
                "post_type", "message", "message_type", "group",
                "message_id", 1, "user_id", 1, "message", "群消息");
        assertThat(parser.parse(event)).isEmpty();
    }

    @Test
    void ignoresNonMessageEvents() {
        assertThat(parser.parse(Map.of("post_type", "notice", "notice_type", "group_upload"))).isEmpty();
        assertThat(parser.parse(Map.of("post_type", "meta_event", "meta_event_type", "heartbeat"))).isEmpty();
    }

    @Test
    void ignoresEmptyText() {
        Map<String, Object> event = Map.of(
                "post_type", "message", "message_type", "private",
                "message_id", 1, "user_id", 1, "message", List.of());
        assertThat(parser.parse(event)).isEmpty();
    }
}
