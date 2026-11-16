package moe.fanhua.girlfriend.emotion;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 情绪推断：基于关键词的确定性规则（v1 不额外调用模型，省成本、可预测）。
 * 只影响措辞，不改变事实；用户可全局关闭。
 */
@Service
public class EmotionService {

    private final EmotionRepository repository;

    @Value("${app.emotion.enabled:true}")
    private boolean enabled;

    public EmotionService(EmotionRepository repository) {
        this.repository = repository;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** 根据用户这句话推断情绪态与强度。 */
    public Emotion infer(String text) {
        String t = text == null ? "" : text;
        if (containsAny(t, "累", "困", "难受", "不开心", "烦", "压力", "焦虑", "难过", "崩溃")) {
            return Emotion.CONCERNED;
        }
        if (containsAny(t, "哈哈", "开心", "太好了", "成功", "搞定", "嘿嘿", "棒")) {
            return Emotion.CHEERFUL;
        }
        if (containsAny(t, "怎么办", "帮我", "建议", "要不要")) {
            return Emotion.SUPPORTIVE;
        }
        if (containsAny(t, "为什么", "是什么", "吗？", "吗?", "?")) {
            return Emotion.CURIOUS;
        }
        if (containsAny(t, "晚安", "睡觉", "休息", "安静")) {
            return Emotion.CALM;
        }
        return Emotion.NEUTRAL;
    }

    @Transactional
    public Emotion update(Long conversationId, String userText) {
        if (!enabled) {
            return Emotion.NEUTRAL;
        }
        Emotion inferred = infer(userText);
        EmotionStateEntity state = repository.findByConversationId(conversationId)
                .orElseGet(() -> new EmotionStateEntity(conversationId));
        state.update(inferred, 0.6);
        repository.save(state);
        return inferred;
    }

    @Transactional(readOnly = true)
    public Emotion current(Long conversationId) {
        if (!enabled) {
            return Emotion.NEUTRAL;
        }
        return repository.findByConversationId(conversationId)
                .map(s -> Emotion.valueOf(s.getEmotion()))
                .orElse(Emotion.NEUTRAL);
    }

    private boolean containsAny(String text, String... keywords) {
        for (String k : keywords) {
            if (text.contains(k)) {
                return true;
            }
        }
        return false;
    }
}
