package moe.fanhua.girlfriend.gateway;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChatMessageSplitterTest {

    @Test
    void splitsOnMarker() {
        List<String> parts = ChatMessageSplitter.split("在的在的|||刚在忙别的|||怎么啦");
        assertThat(parts).containsExactly("在的在的", "刚在忙别的", "怎么啦");
    }

    @Test
    void keepsSingleShortReply() {
        assertThat(ChatMessageSplitter.split("嗯嗯，在的")).containsExactly("嗯嗯，在的");
    }

    @Test
    void ignoresEmptySegments() {
        assertThat(ChatMessageSplitter.split("第一句|||   |||第二句"))
                .containsExactly("第一句", "第二句");
    }

    @Test
    void longReplyWithoutMarkerIsSplitBySentence() {
        String longReply = "今天去超市买了很多东西，排队排了半个小时才结账完毕。"
                + "回来以后又收拾了房间，把衣服都洗了，累死了！"
                + "晚上想早点睡，明天还得早起开会，而且还有一堆报表要做，真是没完没了。"
                + "不过想想周末能休息，也就还行吧。";
        List<String> parts = ChatMessageSplitter.split(longReply);

        assertThat(longReply.length()).isGreaterThan(80);
        assertThat(parts.size()).isGreaterThan(1);
        assertThat(parts).allSatisfy(p -> assertThat(p.length()).isLessThanOrEqualTo(60));
    }

    @Test
    void capsSegmentCount() {
        List<String> parts = ChatMessageSplitter.split("a|||b|||c|||d|||e|||f|||g|||h");
        assertThat(parts).hasSize(5);
    }

    @Test
    void handlesBlank() {
        assertThat(ChatMessageSplitter.split("")).isEmpty();
        assertThat(ChatMessageSplitter.split(null)).isEmpty();
    }
}
